#include <algorithm>
#include <cstdlib>
#include <cstring>
#include <thread>
#include "render/targets.h"
#include "core/prof.h"
#include "frame_delays.h"

#include "core/error.h"
#include "core/log.h"
#include "render/renderer.h"
#include "vulkan/device.h"
#include "vulkan/render_pass.h"

namespace at {
    VkRenderPass DrawTarget::renderPass(VkAttachmentLoadOp colorLoad, VkAttachmentLoadOp depthLoad) {
        return pass.handle(colorLoad, depthLoad);
    }

    bool DrawTarget::hasDepth() const {
        return pass.hasDepth();
    }

    static VkFramebuffer createFramebuffer(const Device &device, RenderPassType &pass, VkImageView color, VkImageView depth,
                                           u32 width, u32 height) {
        VkImageView attachments[2] = {color, depth};
        VkFramebufferCreateInfo info{VK_STRUCTURE_TYPE_FRAMEBUFFER_CREATE_INFO};
        info.renderPass = pass.compatible();
        info.attachmentCount = depth ? 2 : 1;
        info.pAttachments = attachments;
        info.width = width;
        info.height = height;
        info.layers = 1;
        VkFramebuffer created;
        check(vkCreateFramebuffer(device.handle, &info, nullptr, &created), "vkCreateFramebuffer");
        return created;
    }

    // frames in flight can still use it
    static void retire(const Device &device, VkFramebuffer framebuffer) {
        if (!framebuffer) return;
        Renderer::get().defer([device = device.handle, framebuffer] { vkDestroyFramebuffer(device, framebuffer, nullptr); });
    }

    Framebuffer::Framebuffer(const Device &device, MemoryAllocator &allocator, RenderPassType &pass, u32 width,
                             u32 height)
        : DrawTarget(pass), device(device), widthValue(width), heightValue(height) {
        color = std::make_unique<GpuImage>(device, allocator, width, height, 1, pass.colorFormat,
                                           VK_IMAGE_ASPECT_COLOR_BIT,
                                           VK_IMAGE_USAGE_COLOR_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT |
                                           VK_IMAGE_USAGE_TRANSFER_SRC_BIT |
                                           VK_IMAGE_USAGE_TRANSFER_DST_BIT);
        if (pass.hasDepth()) {
            depth = std::make_unique<GpuImage>(device, allocator, width, height, 1, pass.depthFormat,
                                               device.depthAspect,
                                               VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT);
        }
        handle = createFramebuffer(device, pass, color->view, depth ? depth->view : VK_NULL_HANDLE, width, height);
        texture.attach(color.get(), true);
        if (depth) Renderer::get().trackDepth(depth.get());
    }

    Framebuffer::~Framebuffer() {
        vkDestroyFramebuffer(device.handle, handle, nullptr);
        vkDestroyFramebuffer(device.handle, otherHandle, nullptr);
    }

    VkFramebuffer Framebuffer::framebuffer(VkImageView otherDepth, u64 serial) {
        if (!otherHandle || otherSerial != serial) {
            retire(device, otherHandle);
            otherHandle = VK_NULL_HANDLE;
            otherHandle = createFramebuffer(device, pass, color->view, otherDepth, widthValue, heightValue);
            otherSerial = serial;
        }
        return otherHandle;
    }

    SurfaceTarget::SurfaceTarget(const Device &device, MemoryAllocator &allocator, void *window,
                                 WindowSizeFunction windowSize,
                                 RenderPassType &pass, Presenter &presenter)
        : DrawTarget(pass), device(device), allocator(allocator), window(window), windowSize(windowSize),
          presenter(presenter), windowExtent(drawableExtent()) {
    }

    SurfaceTarget::~SurfaceTarget() {
        destroyResources();
    }

    u32 SurfaceTarget::width() const {
        return presenter.width;
    }

    u32 SurfaceTarget::height() const {
        return presenter.height;
    }

    VkImage SurfaceTarget::image() const {
        return presenter.images[static_cast<std::size_t>(imageIndex)];
    }

    u64 SurfaceTarget::sampledImage() {
        if (imageIndex < 0 || !presenter.sampleable || sampledViews.empty()) return Texture::EMPTY;
        const auto index = static_cast<std::size_t>(imageIndex);
        u64 &handle = sampledViews[index];
        if (handle == Texture::EMPTY) {
            Context &context = Renderer::get().context();
            // exactly one source texel per pixel, and keep the presenter's GENERAL layout
            try {
                handle = context.textures->acquire(presenter.views[index], context.samplers->get({}), presenter.layout);
            } catch (const Error &error) {
                // keep existing descriptors alive until the surface is idle when it is created again
                log::warn("Cannot bind the shared image, keeping the scene copy: %s", error.what());
                presenter.sampleable = false;
                return Texture::EMPTY;
            }
        }
        return handle;
    }

    VkFramebuffer SurfaceTarget::framebuffer() {
        if (imageIndex < 0 && !acquire()) return VK_NULL_HANDLE;
        return framebuffers[static_cast<std::size_t>(imageIndex)];
    }

    VkFramebuffer SurfaceTarget::framebuffer(VkImageView otherDepth, u64 serial) {
        if (otherSerial != serial) {
            for (VkFramebuffer &framebuffer: otherFramebuffers) retire(device, framebuffer);
            otherFramebuffers.clear();
            otherSerial = serial;
        }
        otherFramebuffers.resize(framebuffers.size(), VK_NULL_HANDLE);
        const auto index = static_cast<std::size_t>(imageIndex);
        VkFramebuffer &framebuffer = otherFramebuffers[index];
        if (!framebuffer) framebuffer = createFramebuffer(presenter.views[index], otherDepth);
        return framebuffer;
    }

    void SurfaceTarget::sync(SubmitSync &sync, VkCommandBuffer commands, bool presenting) {
        if (imageIndex < 0) return;
        presenter.sync(sync, commands, static_cast<u32>(imageIndex), !waited, presenting);
        waited = true;
    }

    bool SurfaceTarget::present() {
        bool presented = presenter.present(static_cast<u32>(imageIndex));
        if (!presented) valid = false;
        return presented;
    }

    void SurfaceTarget::endFrame(VkExtent2D extent) {
        frameCounter++;
        imageIndex = -1;
        waited = false;
        startedThisFrame = false;
        depthStarted = false;
        written = false;
        windowExtent = extent;
        if (extent.width != presenter.width || extent.height != presenter.height) valid = false;
    }

    bool SurfaceTarget::acquire() {
        delays::Scope acquire(delays::Acquire);
        prof::Scope timed(prof::ACQUIRE);

        static const int presentEvery = [] {
            const char *value = std::getenv("ASTATINE_PRESENT_EVERY");
            return value ? std::max(std::atoi(value), 1) : 1;
        }();
        if (presentEvery > 1 && frameCounter % presentEvery != 0) return false;
        for (int attempt = 0; attempt < 2; attempt++) {
            if (!valid && !recreate()) return false;
            int index = -1;
            Renderer::get().waiting([&] { index = presenter.acquire(acquireSemaphore); });
            if (index >= 0) {
                imageIndex = index;
                return true;
            }
            valid = false;
        }
        return false;
    }

    bool SurfaceTarget::recreate() {
        // a minimized window can report zero pixels
        // endFrame still runs, and supplies a new extent when the window is restored
        if (!windowExtent.width || !windowExtent.height) return false;
        device.waitIdle();
        destroyResources();
        if (!presenter.create(windowExtent.width, windowExtent.height, vsync)) return false;
        log::info("Surface resized to %ux%u", presenter.width, presenter.height);
        depth = std::make_unique<GpuImage>(device, allocator, presenter.width, presenter.height, 1, pass.depthFormat,
                                           device.depthAspect,
                                           VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT);
        framebuffers.resize(presenter.views.size());
        if (presenter.sampleable) sampledViews.resize(presenter.views.size(), Texture::EMPTY);
        for (std::size_t i = 0; i < presenter.views.size(); i++) {
            framebuffers[i] = createFramebuffer(presenter.views[i], depth->view);
        }
        valid = true;
        return true;
    }

    VkExtent2D SurfaceTarget::drawableExtent() const {
        int width = 0, height = 0;
        if (!windowSize(window, &width, &height) || width <= 0 || height <= 0) return {};
        return {static_cast<u32>(width), static_cast<u32>(height)};
    }

    VkFramebuffer SurfaceTarget::createFramebuffer(VkImageView color, VkImageView depth) const {
        return at::createFramebuffer(device, pass, color, depth, presenter.width, presenter.height);
    }

    void SurfaceTarget::destroyResources() {
        for (VkFramebuffer framebuffer: framebuffers) vkDestroyFramebuffer(device.handle, framebuffer, nullptr);
        framebuffers.clear();
        for (VkFramebuffer framebuffer: otherFramebuffers) vkDestroyFramebuffer(device.handle, framebuffer, nullptr);
        otherFramebuffers.clear();
        for (u64 handle: sampledViews) {
            if (handle != Texture::EMPTY) Renderer::get().context().textures->release(handle);
        }
        sampledViews.clear();
        depth.reset();
        valid = false;
    }
} // namespace at
