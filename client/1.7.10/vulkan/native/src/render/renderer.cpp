#include "render/renderer.h"

#include "core/error.h"
#include "core/log.h"
#include "core/prof.h"
#include "frame_delays.h"
#include "render/geometry.h"
#include "render/pipeline_key.h"
#include "render/pipelines.h"
#include "render/targets.h"
#include "render/texture.h"
#include "backend/backend.h"
#include "terrain/terrain.h"
#include "vulkan/descriptors.h"
#include "vulkan/device.h"
#include "vulkan/frame.h"
#include "vulkan/instance.h"
#include "vulkan/memory.h"
#include "vulkan/render_pass.h"
#include "vulkan/dxgi_presenter.h"
#include "vulkan/offscreen_presenter.h"
#include "vulkan/swapchain.h"

#include <algorithm>
#include <bit>
#include <cstdlib>
#include <cstring>
#include <optional>

namespace at {
    Renderer *Renderer::instance = nullptr;
    static std::unique_ptr<Instance> vulkanInstance;
    static VkSurfaceKHR windowSurface = VK_NULL_HANDLE;
    static WindowSystem windowSystem;

    const Instance &Renderer::vulkan() {
        return *at::vulkanInstance;
    }

    Context::Context() = default;

    Context::~Context() = default;

    void Renderer::initialize(const WindowSystem &system, bool validation, std::string cacheFile) {
        if (instance) fail("Renderer is already initialized");
        windowSystem = system;

        bool headless = !system.createSurface;
        PFN_vkGetInstanceProcAddr getInstanceProcAddr = headless ? loadVulkanLoader() : system.getInstanceProcAddr();
        if (!getInstanceProcAddr) fail(headless ? "No Vulkan loader (vulkan-1 / libvulkan.so.1)" : "SDL has no Vulkan loader");
        std::vector<std::string> extensions;
        if (!headless) {
            u32 count = 0;
            const char *const*names = system.getInstanceExtensions(&count);
            if (!names) fail("SDL has no Vulkan support");
            extensions.assign(names, names + count);
        }
        vulkanInstance = std::make_unique<Instance>(getInstanceProcAddr, extensions, validation);
        if (headless) {
            log::info("Headless: no window surface");
        } else if (!system.createSurface(system.window, vulkanInstance->handle, nullptr, &windowSurface)) {
            fail("Unable to create a Vulkan surface");
        }
        new Renderer(windowSurface, system, std::move(cacheFile));
        instance->startThread();
    }

    void Renderer::shutdown() {
        if (instance) {
            instance->stopThread();
            delete instance;
            instance = nullptr;
        }
        if (vulkanInstance) {
            if (windowSurface) windowSystem.destroySurface(vulkanInstance->handle, windowSurface, nullptr);
            windowSurface = VK_NULL_HANDLE;
            vulkanInstance.reset();
        }
    }

    static std::unique_ptr<Presenter> createPresenter(const Device &device, VkSurfaceKHR surface,
                                                      const WindowSystem &system, MemoryAllocator &allocator) {
        if (surface == VK_NULL_HANDLE) return std::make_unique<OffscreenPresenter>(device, allocator);
#ifdef _WIN32
        // on NVIDIA the default is our own DXGI flip swapchain, where Vulkan draws straight into the back buffers and a
        // present thread calls Present
        // NVIDIA's own Vulkan present copies each frame in a hidden DX12 context, and vkQueuePresentKHR does not return
        // until the GPU has finished the frame
        // that leaves the GPU idle between frames and can halve the FPS
        // other GPUs keep the plain Vulkan swapchain, and ASTATINE_PRESENTER=vulkan or =dxgi overrides the choice
        const char *presenterChoice = std::getenv("ASTATINE_PRESENTER");
        bool useDxgi = presenterChoice ? std::strcmp(presenterChoice, "dxgi") == 0 : device.vendorId == 0x10DE;
        if (useDxgi && device.interop && system.nativeWindow) {
            int width = 0, height = 0;
            system.windowSize(system.window, &width, &height);
            try {
                auto presenter = std::make_unique<DxgiPresenter>(device, system.nativeWindow,
                                                                 static_cast<u32>(std::max(width, 1)),
                                                                 static_cast<u32>(std::max(height, 1)));
                log::info("Presenting through a DXGI swapchain");
                return presenter;
            } catch (const std::exception &error) {
                log::warn("DXGI presentation is unavailable, using the Vulkan swapchain: %s", error.what());
            }
        }
#endif
        return std::make_unique<Swapchain>(device, surface);
    }

    Renderer::Renderer(VkSurfaceKHR surfaceHandle, const WindowSystem &system, std::string cacheFile) {
        instance = this;
        contextValue = std::make_unique<Context>();
        Context &context = *contextValue;
        context.device = std::make_unique<Device>(*vulkanInstance, surfaceHandle);
        Device &device = *context.device;
        context.allocator = std::make_unique<MemoryAllocator>(device);
        context.shaders = std::make_unique<ShaderLibrary>(device);
        context.pipelines = std::make_unique<Pipelines>(device, *context.shaders, std::move(cacheFile));
        context.samplers = std::make_unique<Samplers>(device);
        if (device.bindless) {
            context.textures = std::make_unique<BindlessTextureTable>(device, context.pipelines->textureSetLayout);
        } else {
            context.textures = std::make_unique<BoundTextureTable>(device, context.pipelines->textureSetLayout);
        }
        context.geometry = std::make_unique<GeometryArena>(device, *context.allocator);

        for (u32 i = 0; i < FRAMES; i++) frames.push_back(std::make_unique<FrameResources>(device));
        stream = std::make_unique<FrameStream>(device, *context.allocator, STREAM_SIZE, FRAMES,
                                               VK_BUFFER_USAGE_VERTEX_BUFFER_BIT | VK_BUFFER_USAGE_INDEX_BUFFER_BIT |
                                               VK_BUFFER_USAGE_INDIRECT_BUFFER_BIT
                                               |
                                               VK_BUFFER_USAGE_TRANSFER_SRC_BIT);
        records = std::make_unique<FrameStream>(device, *context.allocator, RECORDS_PER_FRAME * sizeof(DrawRecord),
                                                FRAMES,
                                                VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        sections = std::make_unique<FrameStream>(device, *context.allocator, SECTIONS_PER_FRAME * sizeof(SectionDraw),
                                                 FRAMES,
                                                 VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        environments = std::make_unique<FrameStream>(device, *context.allocator,
                                                     ENVIRONMENTS_PER_FRAME * sizeof(EnvironmentBlock), FRAMES,
                                                     VK_BUFFER_USAGE_STORAGE_BUFFER_BIT);
        offscreenDepthPass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Offscreen, 0,
                                                              VK_FORMAT_B8G8R8A8_UNORM,
                                                              device.depthFormat);
        offscreenColorPass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Offscreen, 1,
                                                              VK_FORMAT_B8G8R8A8_UNORM,
                                                              VK_FORMAT_UNDEFINED);

        offscreenFloatPass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Offscreen, 3,
                                                              VK_FORMAT_R16G16B16A16_SFLOAT,
                                                              VK_FORMAT_UNDEFINED);
        offscreenTenBitPass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Offscreen, 4,
                                                               VK_FORMAT_A2B10G10R10_UNORM_PACK32,
                                                               VK_FORMAT_UNDEFINED);
        presenter = createPresenter(device, surfaceHandle, system, *context.allocator);
        surfacePass = std::make_unique<RenderPassType>(device, RenderPassType::Kind::Surface, 2, presenter->format,
                                                       device.depthFormat, presenter->layout);
        surface = std::make_unique<SurfaceTarget>(device, *context.allocator, system.window, system.windowSize,
                                                  *surfacePass, *presenter);
        target = surface.get();
        requested = target;
        const char *directChoice = std::getenv("ASTATINE_DIRECT");
        directAllowed = !directChoice || std::strcmp(directChoice, "0") != 0;
        if (const char *keep = std::getenv("ASTATINE_DIRECT_KEEP_MS")) {
            retainDirect = false;
            directKeepNanos = static_cast<u64>(std::strtoull(keep, nullptr, 10)) * 1'000'000;
        }
        RenderPassType *passes[] = {offscreenDepthPass.get(), offscreenColorPass.get(), surfacePass.get(),
                                    offscreenFloatPass.get(), offscreenTenBitPass.get()};
        context.pipelines->prewarm(layouts, passes);
        createFrameSet();
        writing.data = static_cast<u8 *>(std::calloc(1, CHUNK_SIZE));
        if (!writing.data) fail("Out of memory for a command chunk");
        writing.capacity = CHUNK_SIZE;
        streamCellValue = static_cast<u64>(reinterpret_cast<std::uintptr_t>(writing.data));
        quadIndices = std::make_unique<GpuBuffer>(device, *context.allocator, u64(MAX_QUADS) * 6 * 4 * 2,
                                                  VK_BUFFER_USAGE_INDEX_BUFFER_BIT | VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                                                  VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT);
        uploadQuadIndices();
        fallback = std::make_unique<Texture>();
        allocateTexture(fallback.get(), 1, 1, 1);
        u32 white = 0xFFFFFFFFu;
        uploadTexture(fallback.get(), 0, 0, 0, 1, 1, reinterpret_cast<const u8 *>(&white), 1);
        terrain = std::make_unique<Terrain>(*this);
    }

    Renderer::~Renderer() {
        Context &context = *contextValue;
        context.pipelines->stop();
        context.device->waitIdle();
        try {
            context.pipelines->save();
        } catch (const std::exception &error) {
            log::warn("Unable to save the pipeline cache: %s", error.what());
        }
        for (auto &resources: frames) resources->await();
        backend::Backend::shutdown();
        for (auto &resources: frames) resources->await();
        terrain.reset();
        fallback.reset();
        motionBlur.reset();
        std::vector<Framebuffer *> liveFramebuffers(framebuffers.begin(), framebuffers.end());
        for (Framebuffer *framebuffer: liveFramebuffers) delete framebuffer;
        framebuffers.clear();
        std::vector<Texture *> liveTextures;
        {
            std::lock_guard guard(texturesLock);
            liveTextures.assign(textures.begin(), textures.end());
        }
        for (Texture *texture: liveTextures) texture->detach();
        for (auto &resources: frames) resources->await();
        frames.clear();
        quadIndices.reset();
        stream.reset();
        records.reset();
        sections.reset();
        environments.reset();
        vkDestroyDescriptorPool(context.device->handle, framePool, nullptr);
        surface.reset();
        presenter.reset();
        offscreenDepthPass.reset();
        offscreenColorPass.reset();
        offscreenFloatPass.reset();
        offscreenTenBitPass.reset();
        surfacePass.reset();

        for (Readback &slot: readbacks) slot.buffer.reset();
        context.geometry.reset();
        context.textures.reset();
        context.samplers.reset();
        context.pipelines.reset();
        context.shaders.reset();
        context.allocator.reset();
        context.device.reset();
        // shutdown has drained the queue and joined the worker
        for (const Chunk &chunk: freeChunks) std::free(chunk.data);
        std::free(pendingDedicated.data);
        std::free(writing.data);
    }

    void Renderer::defer(std::function<void()> release) {
        FrameResources *owner = recording ? frame : frames[(frameIndex + FRAMES - 1) % FRAMES].get();
        owner->defer(std::move(release));
    }

    void Renderer::track(Texture *texture) {
        ensureRecording();
        if (texture->pendingSerial == serial) return;
        texture->pendingSerial = serial;
        pendingTextures.push_back(texture);
    }

    void Renderer::trackDepth(GpuImage *image) {
        ensureRecording();
        pendingDepth.push_back(image);
    }

    // the game clears the window at the start of every frame, then draws into its own picture and copies that over the
    // window
    // a clear that nothing was drawn after is held back until the window is bound again, and dropped when the copy
    // replaces the window anyway
    void Renderer::holdSurfaceClear() {
        if (target != surface.get() || passActive || externalPass || pendingClear == 0 || !surface->blitTarget()) return;
        heldClear |= pendingClear;
        std::memcpy(heldClearColor, clearColorValue, sizeof(heldClearColor));
        heldClearDepth = clearDepthValue;
        pendingClear = 0;
    }

    void Renderer::restoreSurfaceClear() {
        if (target != surface.get() || heldClear == 0) return;
        pendingClear |= heldClear;
        std::memcpy(clearColorValue, heldClearColor, sizeof(heldClearColor));
        clearDepthValue = heldClearDepth;
        heldClear = 0;
    }

    void Renderer::bindTarget(DrawTarget *next) {
        requested = next;
        switchTarget(next == direct ? surface.get() : next);
    }

    // the game draws every frame into its own picture and then copies that over the whole window
    // while the picture is the size of the window and nobody reads it, the game draws straight into the window and the
    // copy is dropped
    // decided once per frame, here, from what the frame that just ended did
    void Renderer::updateDirect() {
        Framebuffer *next = directNext;
        directNext = nullptr;
        // more than one full-window copy in a frame means the pictures are layered, so keep copying
        if (frameBlits != 1) next = nullptr;
        frameBlits = 0;
        // menu blur samples the picture each frame, so keep the offscreen image while it is read and resume direct
        // draws after one clean frame
        if (pictureRead && next == sampledPicture) next = nullptr;
        else sampledPicture = nullptr;
        pictureRead = false;
        if (directHold) {
            directHold--;
            next = nullptr;
        }
        if (!directAllowed || externalPass || directBlocked.load(std::memory_order_relaxed)) next = nullptr;
        if (next && (next->width() != surface->width() || next->height() != surface->height())) next = nullptr;
        // a picture that is still bound as a texture can be sampled without being bound again
        for (int unit = 0; next && unit < RenderState::UNITS; unit++) {
            if (state.boundTexture(unit) == &next->texture) next = nullptr;
        }
        if (next == direct) return;
        // a layered frame or a reader can end the run of direct draws
        // keep its final picture before switching the game back to its own texture
        if (retainedSlot >= 0) directCopyBack();
        direct = next;
        DrawTarget *wanted = requested == direct ? surface.get() : requested;
        if (wanted != target) {
            target = wanted;
            state.dirty |= RenderState::VIEWPORT | RenderState::ENVIRONMENT;
        }
    }

    // something is about to read the picture that is being drawn straight into the window
    // copy what the window has so far into it, and go back to copying for a while, as readers tend to come every frame
    void Renderer::directResolve() {
        directHold = 240;
        directCopyBack();
    }

    void Renderer::exposeFramebuffer(Framebuffer *framebuffer) {
        directBlocked.store(true, std::memory_order_relaxed);
        if (direct && framebuffer == direct) {
            detachDirect();
            flush();
        }
    }

    void Renderer::detachDirect() {
        if (!direct) return;
        Framebuffer *picture = direct;
        directResolve();
        direct = nullptr;
        if (requested == picture && target == surface.get()) switchTarget(picture);
    }

    // between two frames the window has no image yet, so what needs the last picture has to use the game's own one
    void Renderer::keepLastPicture() {
        if (direct && requested == direct && surface->imageIndex < 0) detachDirect();
    }

    // if a read arrives between frames, the private DXGI image still has exactly the last picture
    // acquire it again once, then finish the copy before any resize can retire that image
    // no back buffer is ever read this way
    void Renderer::directCopyBack() {
        if (!direct || !direct->color) return;
        ensureRecording();
        int slot = retainedSlot;
        retainedSlot = -1;
        if (slot >= 0 && surface->imageIndex < 0) {
            // a clear for the next frame must not acquire or overwrite a new surface while this read still refers to
            // the previous picture
            auto savedClear = pendingClear;
            if (target == surface.get()) pendingClear = 0;
            endPass();
            SubmitSync sync;
            presenter->reclaim(sync, main, static_cast<u32>(slot));
            copyDirectImage(presenter->images[slot]);
            submitWhy = "read previous picture";
            submit(sync);
            frame->await();
            beginRecording();
            if (target == surface.get()) pendingClear = savedClear;
        } else if (surface->imageIndex >= 0) {
            endPass();
            copyDirectImage(surface->image());
        }
        // between two frames, the picture already has what was last copied from the window
        // ending the pass here would carry out the clear of the next frame and copy that instead
    }

    void Renderer::copyDirectImage(VkImage source) {
        // after a resize in the middle of a frame the picture still has the old size, and the copy would run past its
        // edge
        // skip it, as updateDirect drops direct drawing in the next frame for a picture that does not match the window
        if (direct->width() != surface->width() || direct->height() != surface->height()) return;
        VkImage image = direct->color->handle;
        auto width = static_cast<i32>(surface->width()), height = static_cast<i32>(surface->height());
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, surface->layout(), VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.srcOffsets[0] = {.x = 0, .y = height, .z = 0};
        region.srcOffsets[1] = {.x = width, .y = 0, .z = 1};
        region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.dstOffsets[0] = {.x = 0, .y = 0, .z = 0};
        region.dstOffsets[1] = {.x = width, .y = height, .z = 1};
        vkCmdBlitImage(main, source, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1,
                       &region, VK_FILTER_NEAREST);
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, surface->layout());
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        directKeptAt = prof::now();
    }

    void Renderer::switchTarget(DrawTarget *next) {
        if (next == target) return;
        ensureRecording();
        holdSurfaceClear();
        endPass();
        if (next->pass.flipY() != target->pass.flipY()) state.dirty |= RenderState::ENVIRONMENT;
        target = next;
        restoreSurfaceClear();
        state.dirty |= RenderState::VIEWPORT;
    }

    void Renderer::bindSurface() {
        bindTarget(surface.get());
    }

    Framebuffer *Renderer::createFramebuffer(u32 width, u32 height, bool depth, u32 bits) {
        Context &context = *contextValue;
        auto *framebuffer = new Framebuffer(*context.device, *context.allocator,
                                            bits == 64 ? *offscreenFloatPass : bits == 30 ? *offscreenTenBitPass : depth ? *offscreenDepthPass : *offscreenColorPass,
                                            width, height);
        framebuffers.insert(framebuffer);
        return framebuffer;
    }

    void Renderer::releaseFramebuffer(Framebuffer *framebuffer) {
        if (direct == framebuffer) {
            retainedSlot = -1;
            direct = nullptr;
        }
        if (directNext == framebuffer) directNext = nullptr;
        if (sampledPicture == framebuffer) sampledPicture = nullptr;
        if (gradeTarget == framebuffer) gradeTarget = nullptr;
        if (requested == framebuffer) requested = target;
        if (motionBlur) motionBlur->forget(framebuffer);
        if (target == framebuffer) {
            endPass();
            pendingClear = 0;
            bindTarget(surface.get());
        }
        framebuffer->texture.detach();
        framebuffers.erase(framebuffer);
        defer([framebuffer] { delete framebuffer; });
    }

    void Renderer::worldDepth(i32 step) {
        if (step < 0) {
            if (!motionBlur) return;
            if (passActive) endPass();
            motionBlur->release();
            return;
        }
        ensureRecording();
        flushBatch();
        if (externalPass) return;
        if (step > 0) {
            if (!motionBlur) motionBlur = std::make_unique<MotionBlur>(*this);
            // a clear that still waits goes to the new depth buffer, together with the color
            if (passActive) endPass();
            if (!motionBlur->beginWorld(target)) return;
        } else {
            if (!motionBlur || !motionBlur->drawing(target)) return;
            endPass();
            motionBlur->endWorld();
        }
        pendingClear |= CLEAR_DEPTH;
        clearDepthValue = 1.0f;
    }

    void Renderer::blurMotion(const MotionBlur::Motion &motion) {
        ensureRecording();
        flushBatch();
        if (externalPass) return;
        if (!motionBlur) motionBlur = std::make_unique<MotionBlur>(*this);
        // a depth clear that still waits needs no pass of its own, as the blur's pass does it
        const u32 waitingClear = passActive ? 0 : pendingClear & CLEAR_DEPTH;
        pendingClear &= ~waitingClear;
        endPass();
        pendingClear |= waitingClear;
        motionBlur->apply(motion);
        forgetBindings();
        boundSets[0] = boundSets[1] = 0;
        state.dirty |= RenderState::TEXTURES;
    }

    void Renderer::setGrade(Framebuffer *picture, const Grade &values, bool keepHurt) {
        if (recording) {
            flushBatch();
            releaseHeld();
        }
        gradeTarget = picture;
        grade = values;
        gradeKeepsHurt = keepHurt;
        if (recording) pushGrade();
    }

    void Renderer::pushGrade() {
        vkCmdPushConstants(main, contextValue->pipelines->layout, VK_SHADER_STAGE_FRAGMENT_BIT, GRADE_OFFSET, sizeof(grade), &grade);
    }

    bool Renderer::painting() const {
        return gradeTarget && requested == gradeTarget && !externalPass;
    }

    u32 Renderer::paint() {
        enum : u32 { NONE, FULL, LIGHT, PREMULTIPLIED, SQUARED, KEEP, HURT };
        if (!painting() || rawColors || state.programKind || state.customProgramValue) return NONE;
        const u64 pipeline = state.pipelineState();
        if ((key::field(pipeline, key::COLOR_MASK_SHIFT, 4) & 7) == 0 || key::has(pipeline, key::LOGIC_OP)) return NONE;
        if (const Texture *texture = state.boundTexture(0); texture && texture->finished && state.textureEnabled(0)) return NONE;
        if (keepColors) return KEEP;
        if (gradeKeepsHurt && state.overlayEnabled) return HURT;
        if (!key::has(pipeline, key::BLEND)) return FULL;
        const u32 source = key::field(pipeline, key::SOURCE_COLOR_SHIFT, 5);
        switch (key::field(pipeline, key::DESTINATION_COLOR_SHIFT, 5)) {
            case VK_BLEND_FACTOR_ONE_MINUS_SRC_ALPHA: return source == VK_BLEND_FACTOR_ONE ? PREMULTIPLIED : FULL;
            case VK_BLEND_FACTOR_ONE: return source == VK_BLEND_FACTOR_SRC_COLOR ? SQUARED : LIGHT;
            case VK_BLEND_FACTOR_ZERO: return source == VK_BLEND_FACTOR_DST_COLOR ? NONE : FULL;
            // block cracks, vignette and crosshair change the graded color behind them
            default: return NONE;
        }
    }

    // a picture made from the game's has graded colors too, and drawing it back must not grade them again
    void Renderer::markFinished() const {
        if (!gradeTarget || externalPass || requested == gradeTarget || requested == surface.get()) return;
        const Texture *texture = state.boundTexture(0);
        if (texture && state.textureEnabled(0) && (texture->finished || texture == &gradeTarget->texture))
            static_cast<Framebuffer *>(requested)->texture.finished = true;
    }

    void Renderer::setVsync(bool enabled) const {
        surface->setVsync(enabled);
    }

    void Renderer::clear(i32 mask) {
        ensureRecording();
        flushBatch();
        if (externalPass) return;
        releaseHeld();
        u32 colorMask = state.colorMaskValue;
        if ((mask & gl::COLOR_BUFFER_BIT) && colorMask != 0 && colorMask != 0xF) keepLastPicture();
        u32 attachments = 0;
        bool masked = false;
        if ((mask & gl::COLOR_BUFFER_BIT) && colorMask != 0 && !target->ignoresColorClear()) {
            if (colorMask == 0xF) attachments |= CLEAR_COLOR;
            else masked = true;
        }
        if ((mask & gl::DEPTH_BUFFER_BIT) && state.depthMaskValue && target->hasDepth())
            attachments |= CLEAR_DEPTH;
        // a load-op clear ignores the scissor
        // begin the pass with any earlier full clear first, before replacing its values with the clipped clear
        bool clipped = false;
        if (state.scissorTest && (attachments || masked)) {
            VkRect2D area = currentScissor();
            if (!area.extent.width || !area.extent.height) return;
            clipped = area.extent.width != target->width() || area.extent.height != target->height();
            if (clipped && !beginPass()) return;
        }
        if (attachments != 0) {
            std::memcpy(clearColorValue, state.clearColorValue, sizeof(clearColorValue));
            if ((attachments & CLEAR_COLOR) && painting()) {
                for (int color = 0; color < 3; color++) {
                    const float *row = grade.colors + color * 4, *from = state.clearColorValue;
                    clearColorValue[color] = clamp(row[0] * from[0] + row[1] * from[1] + row[2] * from[2] + row[3], 0.0f, 1.0f);
                }
            } else if ((attachments & CLEAR_COLOR) && gradeTarget && requested != surface.get()) {
                static_cast<Framebuffer *>(requested)->texture.finished = false;
            }
            clearDepthValue = state.clearDepthValue;
            // vkCmdClearAttachments is an internal draw on MoltenVK that overwrites the bindings we cache, so restart
            // the pass
            if (passActive && !clipped && !contextValue->device->inPassClears) endPass();
            if (passActive) {
                clearAttachments(attachments);
                if (attachments & CLEAR_DEPTH) depthFar = !clipped && clearDepthValue == 1.0f;
                if (!contextValue->device->inPassClears) {
                    endPass();
                    forgetBindings();
                }
            } else pendingClear |= attachments;
        }
        if (masked) {

            std::memcpy(clearColorValue, state.clearColorValue, sizeof(clearColorValue));
            clearMasked();
        }
    }

    bool Renderer::drawBatched(const VertexLayout &layout, const u8 *source) {
        u32 vertices = plan.vertexCount;
        if (vertices == 0 || vertices > REGION_MAX_VERTICES) return false;
        ensureRecording();
        reserve(0);
        ImmediateRegion *region = nullptr;
        u32 grown = REGION_MIN_VERTICES;
        for (ImmediateRegion &candidate: regions) {
            if (candidate.layout != layout.id || candidate.serial != serial) continue;
            if (candidate.capacity - candidate.used >= vertices) {
                region = &candidate;
                break;
            }
            grown = std::max(grown, std::min(candidate.capacity * 2, REGION_MAX_VERTICES));
        }
        if (!region) {
            u32 capacity = std::max(grown, vertices);
            u64 positionBytes = layout.positionBytes(capacity);
            u64 attributeBytes = layout.attributeBytes(capacity);
            reserve(positionBytes + attributeBytes + 64);
            u32 victim = 0;
            for (u32 slot = 0; slot < REGION_SLOTS; slot++) {
                if (regions[slot].serial != serial) {
                    victim = slot;
                    break;
                }
                if (regionUses[slot] < regionUses[victim]) victim = slot;
            }
            region = &regions[victim];
            if (batchSource == region) flushBatch();
            u64 positions = positionBytes > 0 ? stream->allocate(positionBytes, 16) : 0;
            u64 attributes = attributeBytes > 0 ? stream->allocate(attributeBytes, 16) : 0;
            if (positions == FrameStream::FAILED || attributes == FrameStream::FAILED) {
                *region = ImmediateRegion{};
                return false;
            }
            *region = ImmediateRegion{layout.id, serial, positions, attributes, capacity, 0};
        }
        regionUses[region - regions] = ++regionClock;
        if (!beginPass()) return true;
        u32 first = region->used;
        u8 *positionAddress = layout.split
                                  ? stream->address(region->positions) + static_cast<u64>(first) * VertexLayout::POSITION_SIZE
                                  : nullptr;
        u8 *attributeAddress = region->attributes || !layout.split
                                   ? stream->address(region->attributes) + static_cast<u64>(first) * layout.attributeStride
                                   : nullptr;
        layout.write(source, positionAddress, attributeAddress, vertices, VertexLayout::NO_TANGENTS);
        region->used += vertices;

        bool flat = state.flatShading;
        if (layout.split ? hold(layout, stream->handle(), region->positions,
                                layout.attributeStride > 0 ? stream->handle() : VK_NULL_HANDLE, region->attributes, first, 0, flat)
                         : hold(layout, stream->handle(), region->attributes, VK_NULL_HANDLE, 0, first, 0, flat)) return true;
        if (capturable(true)) {
            VkBuffer buffer = stream->handle();
            if (layout.split) {
                capture(layout, plan.topology, buffer, region->positions,
                        layout.attributeStride > 0 ? buffer : VK_NULL_HANDLE, region->attributes, first, vertices,
                        flat);
            } else {
                capture(layout, plan.topology, buffer, region->attributes, VK_NULL_HANDLE, 0, first, vertices, flat);
            }
            return true;
        }
        if (!bindState(layout, plan.topology)) return true;
        u32 drawRecord = record();
        if (batchSource != region || batchFlat != flat) {
            flushBatch();
            batchSource = region;
            batchFlat = flat;
        }
        VkBuffer buffer = stream->handle();
        if (layout.split) {
            setVertexBuffers(buffer, region->positions, layout.attributeStride > 0 ? buffer : VK_NULL_HANDLE,
                             region->attributes);
        } else {
            setVertexBuffers(buffer, region->attributes, VK_NULL_HANDLE, 0);
        }
        u32 quads = vertices / 4;
        for (u32 quad = 0; quad < quads;) {
            u32 run = std::min(MAX_QUADS, quads - quad);
            if (batchCount == BATCH_SIZE) flushBatch();
            batchIndexCounts[batchCount] = run * 6;
            batchVertexOffsets[batchCount] = first + quad * 4;
            batchRecords[batchCount] = drawRecord;
            batchCount++;
            quad += run;
        }
        return true;
    }

    void Renderer::draw(u32 layoutId, i32 mode, const u8 *source, u32 count) {
        const VertexLayout &layout = layouts[layoutId];
        if (!plan.plan(mode, count, state.flatShading, contextValue->device->triangleFans)) return;
        if (!externalPass && plan.indexing == PrimitivePlan::QUADS && drawBatched(layout, source)) return;
        u32 vertices = plan.vertexCount;
        u64 positionBytes = layout.positionBytes(vertices);
        u64 attributeBytes = layout.attributeBytes(vertices);
        u64 indexBytes = plan.indexing == PrimitivePlan::GENERATED ? u64(plan.indexCount) * 4 : 0;
        if (!prepare(positionBytes + attributeBytes + indexBytes + 64)) return;
        u64 positions = positionBytes > 0 ? stream->allocate(positionBytes, 16) : 0;
        u64 attributes = attributeBytes > 0 ? stream->allocate(attributeBytes, 16) : 0;
        layout.write(source, stream->address(positions), stream->address(attributes), vertices,
                     !externalPass ? VertexLayout::NO_TANGENTS : plan.mode == gl::QUADS ? 4 : plan.mode == gl::TRIANGLES ? 3 : 0);
        u64 indices = writeIndices(indexBytes);
        VkBuffer buffer = stream->handle();
        if (layout.split ? hold(layout, buffer, positions, attributeBytes > 0 ? buffer : VK_NULL_HANDLE, attributes, 0, indices, state.flatShading)
                         : hold(layout, buffer, attributes, VK_NULL_HANDLE, 0, 0, indices, state.flatShading)) return;
        if (!bindState(layout, plan.topology)) return;
        u32 drawRecord = record();
        if (layout.split) {
            setVertexBuffers(buffer, positions, attributeBytes > 0 ? buffer : VK_NULL_HANDLE, attributes);
        } else {
            setVertexBuffers(buffer, attributes, VK_NULL_HANDLE, 0);
        }
        issue(drawRecord, 0, buffer, indices);
    }

    void Renderer::drawMesh(const Mesh *mesh, i32 mode) {
        bool flat = state.flatShading;
        if (!plan.plan(mode, mesh->count, flat, contextValue->device->triangleFans)) return;
        u64 indexBytes = plan.indexing == PrimitivePlan::GENERATED ? u64(plan.indexCount) * 4 : 0;
        if (plan.indexing != PrimitivePlan::QUADS) {
            if (!prepare(indexBytes)) return;
            u64 indices = writeIndices(indexBytes);
            if (holdMesh(mesh, indices, flat)) return;
            if (!bindState(*mesh->layout, plan.topology)) return;
            u32 drawRecord = record();
            bindMesh(mesh->pool);
            issue(drawRecord, mesh->firstVertex, stream->handle(), indices);
            return;
        }
        ensureRecording();
        reserve(0);
        if (!beginPass()) return;
        if (holdMesh(mesh, 0, flat)) return;
        if (capturable(false)) {
            const GeometryPool *pool = mesh->pool;
            if (pool->positions) {
                capture(*mesh->layout, plan.topology, pool->positions->handle, 0,
                        pool->attributes ? pool->attributes->handle : VK_NULL_HANDLE, 0, mesh->firstVertex,
                        plan.vertexCount, flat);
            } else {
                capture(*mesh->layout, plan.topology, pool->attributes->handle, 0, VK_NULL_HANDLE, 0,
                        mesh->firstVertex, plan.vertexCount, flat);
            }
            return;
        }
        if (!bindState(*mesh->layout, plan.topology)) return;
        u32 drawRecord = record();
        if (batchSource != mesh->pool || batchFlat != flat) {
            flushBatch();
            batchSource = mesh->pool;
            batchFlat = flat;
        }
        bindMesh(mesh->pool);
        u32 quads = plan.vertexCount / 4;
        for (u32 quad = 0; quad < quads;) {
            u32 run = std::min(MAX_QUADS, quads - quad);
            if (batchCount == BATCH_SIZE) flushBatch();
            batchIndexCounts[batchCount] = run * 6;
            batchVertexOffsets[batchCount] = mesh->firstVertex + quad * 4;
            batchRecords[batchCount] = drawRecord;
            batchCount++;
            quad += run;
        }
    }

    bool Renderer::holdMesh(const Mesh *mesh, u64 generatedIndices, bool flat) {
        const GeometryPool *pool = mesh->pool;
        if (!pool->positions)
            return hold(*mesh->layout, pool->attributes->handle, 0, VK_NULL_HANDLE, 0, mesh->firstVertex, generatedIndices, flat);
        return hold(*mesh->layout, pool->positions->handle, 0, pool->attributes ? pool->attributes->handle : VK_NULL_HANDLE, 0,
                    mesh->firstVertex, generatedIndices, flat);
    }

    Mesh *Renderer::uploadMesh(u32 layoutId, const u8 *source, u32 count) {
        const VertexLayout &layout = layouts[layoutId];
        GeometryArena &arena = *contextValue->geometry;
        u64 bytes = u64(count) * layout.stride;
        // a new model can upload many small parts in the same frame
        // copy the caller's scratch vertices into the command stream before it reuses them, as draws and releases for
        // this mesh follow in the same stream
        if (bytes && bytes <= CHUNK_SIZE - op::HEADER - 8 - sizeof(op::Handle)) {
            if (Mesh *mesh = arena.tryAllocate(layout, count)) {
                try {
                    command(op::UPLOAD_MESH, op::Handle{reinterpret_cast<u64>(mesh)}, source, static_cast<u32>(bytes));
                } catch (...) {
                    arena.release(mesh);
                    throw;
                }
                return mesh;
            }
        }
        // creating a pool uses the Vulkan allocator, so keep that exclusive, and avoid copying very large meshes into a
        // second buffer
        drain();
        Mesh *mesh = arena.allocate(layout, count);
        stageMesh(mesh, source);
        return mesh;
    }

    void Renderer::stageMesh(const Mesh *mesh, const u8 *source) {
        const VertexLayout &layout = *mesh->layout;
        u32 count = mesh->count;
        u64 positionBytes = layout.positionBytes(count);
        u64 attributeBytes = layout.attributeBytes(count);
        VkBuffer buffer;
        u64 offset;
        u8 *address = stage(positionBytes + attributeBytes, buffer, offset);
        layout.write(source, address, address + positionBytes, count, count % 4 == 0 ? 4 : 0);
        GeometryPool *pool = mesh->pool;
        if (pool->positions && positionBytes > 0) {
            VkBufferCopy region{.srcOffset = offset, .dstOffset = static_cast<u64>(mesh->firstVertex) * VertexLayout::POSITION_SIZE, .size = positionBytes};
            vkCmdCopyBuffer(setup, buffer, pool->positions->handle, 1, &region);
        }
        if (pool->attributes && attributeBytes > 0) {
            VkBufferCopy region{offset + positionBytes, u64(mesh->firstVertex) * pool->attributeStride, attributeBytes};
            vkCmdCopyBuffer(setup, buffer, pool->attributes->handle, 1, &region);
        }
        setupTransfers = true;
    }

    void Renderer::releaseMesh(Mesh *mesh) {
        GeometryArena *geometry = contextValue->geometry.get();
        defer([geometry, mesh] { geometry->release(mesh); });
    }

    void Renderer::allocateTexture(Texture *texture, u32 levels, u32 width, u32 height) {
        Context &context = *contextValue;
        width = std::max(width, 1u);
        height = std::max(height, 1u);
        u32 maxLevels = static_cast<u32>(std::bit_width(std::max(width, height)));
        auto *image = new GpuImage(*context.device, *context.allocator, width, height, clamp(levels, 1u, maxLevels),
                                   VK_FORMAT_B8G8R8A8_UNORM, VK_IMAGE_ASPECT_COLOR_BIT,
                                   VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT |
                                   VK_IMAGE_USAGE_TRANSFER_SRC_BIT);
        texture->attach(image, false);
        state.texturesChanged();
    }

    static bool fitsTextureLevel(const GpuImage *image, u32 level, i32 x, i32 y, u32 width, u32 height) {
        if (!image || level >= image->levels || x < 0 || y < 0 || width == 0 || height == 0) return false;
        return u64(x) + width <= std::max(1u, image->width >> level) &&
               u64(y) + height <= std::max(1u, image->height >> level);
    }

    void Renderer::uploadTexture(Texture *texture, u32 level, i32 x, i32 y, u32 width, u32 height, const u8 *source,
                                 u32) {
        if (!fitsTextureLevel(texture->image, level, x, y, width, height)) return;
        u64 bytes = u64(width) * height * 4;
        VkBuffer buffer;
        u64 offset;
        u8 *address = stage(bytes, buffer, offset);
        std::memcpy(address, source, bytes);
        copyStaged(texture, level, x, y, width, height, buffer, offset);
    }

    void Renderer::copyStaged(Texture *texture, u32 level, i32 x, i32 y, u32 width, u32 height, VkBuffer buffer,
                              u64 offset) {
        GpuImage *image = texture->image;
        if (!image) return;
        bool inlineCopy = texture->usedSerial == serial;
        if (inlineCopy) endPass();
        VkCommandBuffer commands = inlineCopy ? main : setup;
        VkImageLayout oldLayout = inlineCopy ? VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL : texture->layout;
        if (oldLayout != VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL) {
            imageBarrier(commands, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels, oldLayout,
                         VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
            if (!inlineCopy) {
                texture->uploadBase = static_cast<u32>(uploadBounds.size());
                uploadBounds.resize(uploadBounds.size() + image->levels);
            }
        }
        if (!inlineCopy) {
            // an atlas upload can overwrite a sprite uploaded earlier in this same setup batch, and sharing a layout
            // does not order the writes
            // independent mip levels and adjacent rectangles can keep transferring together until a possible overlap
            auto *levels = uploadBounds.data() + texture->uploadBase;
            auto &bounds = levels[level];
            const u32 left = static_cast<u32>(x), top = static_cast<u32>(y);
            const u32 right = left + width, bottom = top + height;
            if (left < bounds.right && top < bounds.bottom && right > bounds.left && bottom > bounds.top) {
                imageBarrier(commands, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                             VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
                std::fill_n(levels, image->levels, UploadBounds{});
            }
            bounds.left = std::min(bounds.left, left);
            bounds.top = std::min(bounds.top, top);
            bounds.right = std::max(bounds.right, right);
            bounds.bottom = std::max(bounds.bottom, bottom);
        }
        VkBufferImageCopy region{};
        region.bufferOffset = offset;
        region.imageSubresource = {VK_IMAGE_ASPECT_COLOR_BIT, level, 0, 1};
        region.imageOffset = {x, y, 0};
        region.imageExtent = {width, height, 1};
        vkCmdCopyBufferToImage(commands, buffer, image->handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region);
        if (inlineCopy) {
            imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                         VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                         VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        } else {
            texture->layout = VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL;
            track(texture);
        }
    }

    void Renderer::endBlurSource() {
        if (blurSource != Texture::EMPTY) {
            blurSource = Texture::EMPTY;
            state.dirty |= RenderState::TEXTURES;
        }
    }

    void Renderer::copyFromTarget(Texture *texture, u32 level, i32 destinationX, i32 destinationY, i32 x, i32 y,
                                  u32 width, u32 height) {
        GpuImage *image = texture->image;
        if (!fitsTextureLevel(image, level, destinationX, destinationY, width, height)) return;
        keepLastPicture();
        texture->finished = painting();
        ensureRecording();
        endPass();
        // BlurRenderer's scene command is a snapshot for a single draw
        // its only consumer renders to a separate FP16 or ten-bit history before any further write to this target, and
        // the render pass dependencies already cover that read
        // all other copies, including scaled captures and shader packs, stay real
        if (state.programKind == 2 && state.programValues[2] == 1.0f && !state.customProgramValue &&
            !externalPass &&
            !level && !x && !y && !destinationX && !destinationY &&
            width == target->width() && height == target->height() &&
            width == image->width && height == image->height) {
            blurFlipY = target == surface.get();
            if (blurFlipY) {
                blurSource = surface->sampledImage();
            } else if (&target->pass == offscreenDepthPass.get() || &target->pass == offscreenColorPass.get()) {
                auto &source = static_cast<Framebuffer *>(target)->texture;
                source.usedSerial = serial;
                blurSource = source.handle();
            }
            if (blurSource != Texture::EMPTY) {
                state.dirty |= RenderState::TEXTURES;
                return;
            }
        }
        if (target == surface.get()) {
            copyFromSurface(image, level, destinationX, destinationY, x, y, width, height);
            texture->usedSerial = serial;
            return;
        }
        auto *source = static_cast<Framebuffer *>(target);
        imageBarrier(main, source->color->handle, VK_IMAGE_ASPECT_COLOR_BIT, 1,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        if (source->color->format != image->format) {

            // converts like glCopyTexSubImage2D, while vkCmdCopyImage needs formats of the same size
            VkImageBlit blit{};
            blit.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
            blit.srcOffsets[0] = {.x = x, .y = y, .z = 0};
            blit.srcOffsets[1] = {.x = x + static_cast<i32>(width), .y = y + static_cast<i32>(height), .z = 1};
            blit.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = level, .baseArrayLayer = 0, .layerCount = 1};
            blit.dstOffsets[0] = {.x = destinationX, .y = destinationY, .z = 0};
            blit.dstOffsets[1] = {.x = destinationX + static_cast<i32>(width), .y = destinationY + static_cast<i32>(height), .z = 1};
            vkCmdBlitImage(main, source->color->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image->handle,
                           VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &blit, VK_FILTER_NEAREST);
        } else {
            VkImageCopy region{};
            region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
            region.srcOffset = {.x = x, .y = y, .z = 0};
            region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = level, .baseArrayLayer = 0, .layerCount = 1};
            region.dstOffset = {.x = destinationX, .y = destinationY, .z = 0};
            region.extent = {.width = width, .height = height, .depth = 1};
            vkCmdCopyImage(main, source->color->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image->handle,
                           VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                           1, &region);
        }
        imageBarrier(main, source->color->handle, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        texture->usedSerial = serial;
    }

    void Renderer::copyFromSurface(const GpuImage *image, u32 level, i32 destinationX, i32 destinationY, i32 x, i32 y,
                                   u32 width, u32 height) const {
        if (surface->imageIndex < 0) return;
        VkImage source = surface->image();
        i32 top = static_cast<i32>(surface->height()) - y;
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, surface->layout(),
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.srcOffsets[0] = {.x = x, .y = top, .z = 0};
        region.srcOffsets[1] = {.x = x + static_cast<i32>(width), .y = top - static_cast<i32>(height), .z = 1};
        region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = level, .baseArrayLayer = 0, .layerCount = 1};
        region.dstOffsets[0] = {.x = destinationX, .y = destinationY, .z = 0};
        region.dstOffsets[1] = {.x = destinationX + static_cast<i32>(width), .y = destinationY + static_cast<i32>(height), .z = 1};
        vkCmdBlitImage(main, source, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, image->handle,
                       VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region,
                       VK_FILTER_NEAREST);
        imageBarrier(main, source, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     surface->layout());
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
    }

    void Renderer::read(const Texture *texture, u8 *destination) {
        GpuImage *image = texture->image;
        if (!image) return;
        if (direct && texture == &direct->texture) directResolve();
        Context &context = *contextValue;
        u64 bytes = static_cast<u64>(image->width) * image->height * 4;
        GpuBuffer readback(*context.device, *context.allocator, bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                           VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                           VK_MEMORY_PROPERTY_HOST_CACHED_BIT);
        ensureRecording();
        endPass();
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        VkBufferImageCopy region{};
        region.imageSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.imageExtent = {.width = image->width, .height = image->height, .depth = 1};
        vkCmdCopyImageToBuffer(main, image->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, readback.handle, 1, &region);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        submitWhy = "flush:readback-sync"; flush();
        std::memcpy(destination, readback.mapped(), bytes);
    }

    u64 Renderer::readbackBegin(const Texture *texture, i32 x, i32 y, i32 width, i32 height) {
        u64 ticket = ++readbackTicket;
        command(op::READBACK, op::Readback{ticket, reinterpret_cast<u64>(texture), x, y, width, height});
        return ticket;
    }

    void Renderer::recordReadback(u64 ticket, const Texture *texture, i32 x, i32 y, i32 width, i32 height) {
        Readback &slot = readbacks[ticket % READBACK_SLOTS];
        slot.ticket = 0;
        slot.pending = false;
        if (direct && texture == &direct->texture) directResolve();
        GpuImage *image = texture->image;
        if (!image || image->format == VK_FORMAT_R16G16B16A16_SFLOAT ||
            image->format == VK_FORMAT_A2B10G10R10_UNORM_PACK32) return;
        i32 left = clamp(x, 0, static_cast<i32>(image->width));
        i32 top = clamp(y, 0, static_cast<i32>(image->height));
        i32 right = clamp(x + width, left, static_cast<i32>(image->width));
        i32 bottom = clamp(y + height, top, static_cast<i32>(image->height));
        if (right == left || bottom == top) return;
        Context &context = *contextValue;
        u64 bytes = static_cast<u64>(right - left) * (bottom - top) * 4;
        if (!slot.buffer || slot.buffer->size < bytes) {
            std::shared_ptr<GpuBuffer> old = std::move(slot.buffer);
            if (old) defer([old] {});
            slot.buffer = std::make_shared<GpuBuffer>(*context.device, *context.allocator, bytes,
                                                      VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                                                      VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT |
                                                      VK_MEMORY_PROPERTY_HOST_COHERENT_BIT,
                                                      VK_MEMORY_PROPERTY_HOST_CACHED_BIT);
        }
        ensureRecording();
        flushBatch();
        endPass();
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        VkBufferImageCopy region{};
        region.imageSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.imageOffset = {left, top, 0};
        region.imageExtent = {.width = static_cast<u32>(right - left), .height = static_cast<u32>(bottom - top), .depth = 1};
        vkCmdCopyImageToBuffer(main, image->handle, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, slot.buffer->handle, 1, &region);
        imageBarrier(main, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        VkMemoryBarrier toHost{VK_STRUCTURE_TYPE_MEMORY_BARRIER};
        toHost.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
        toHost.dstAccessMask = VK_ACCESS_HOST_READ_BIT;
        vkCmdPipelineBarrier(main, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT, 0, 1, &toHost, 0, nullptr, 0,
                             nullptr);
        slot.ticket = ticket;
        slot.submission = submissions;
        slot.frame = frameIndex;
        slot.pending = true;
        slot.width = width;
        slot.copiedWidth = static_cast<u32>(right - left);
        slot.copiedHeight = static_cast<u32>(bottom - top);
        slot.skipColumns = static_cast<u32>(left - x);
        slot.skipRows = static_cast<u32>(top - y);
    }

    // the source is BGRA
    // the three-component loops write one byte too many on purpose, which the next pixel overwrites, so the last pixel
    // of a row is handled apart
    static void convertRow(i32 format, const u8 *in, u8 *out, u32 count) {
        constexpr i32 RGB = 0x1907, RGBA = 0x1908, BGR = 0x80E0, BGRA = 0x80E1;
        u32 value;
        switch (format) {
            case RGB:
                for (u32 i = 0; i + 1 < count; i++, in += 4, out += 3) {
                    std::memcpy(&value, in, 4);
                    value = (value >> 16 & 0xFF) | (value & 0xFF00) | (value & 0xFF) << 16;
                    std::memcpy(out, &value, 4);
                }
                out[0] = in[2];
                out[1] = in[1];
                out[2] = in[0];
                break;
            case BGR:
                for (u32 i = 0; i + 1 < count; i++, in += 4, out += 3) std::memcpy(out, in, 4);
                std::memcpy(out, in, 3);
                break;
            case RGBA:
                for (u32 i = 0; i < count; i++, in += 4, out += 4) {
                    std::memcpy(&value, in, 4);
                    value = (value & 0xFF00FF00) | (value & 0xFF) << 16 | (value >> 16 & 0xFF);
                    std::memcpy(out, &value, 4);
                }
                break;
            case BGRA:
                std::memcpy(out, in, static_cast<u64>(count) * 4);
                break;
            default:
                for (u32 i = 0; i < count; i++, in += 4) *out++ = in[2];
                break;
        }
    }

    bool Renderer::readbackFinish(u64 ticket, i32 format, i32 alignment, u8 *destination) {
        Readback &slot = readbacks[ticket % READBACK_SLOTS];
        if (!readbackArrived(ticket)) {
            drain();
            if (slot.ticket != ticket) return false;
            if (slot.submission == submissions) {
                submitWhy = "flush:readback-finish"; flush();
            } else if (slot.pending && slot.frame != frameIndex) {
                frames[slot.frame]->waitComplete("a frame being read back");
            }
        }
        u32 components = format == 0x1907 || format == 0x80E0 ? 3 : format == 0x1908 || format == 0x80E1 ? 4 : 1;
        u64 rowBytes = static_cast<u64>(slot.width) * components;
        u64 padding = (alignment - rowBytes % alignment) % alignment;
        const u8 *source = slot.buffer->mapped();
        for (u32 row = 0; row < slot.copiedHeight; row++) {
            convertRow(format, source + static_cast<u64>(row) * slot.copiedWidth * 4,
                       destination + (static_cast<u64>(row) + slot.skipRows) * (rowBytes + padding) +
                       static_cast<u64>(slot.skipColumns) * components, slot.copiedWidth);
        }
        slot.arrived.store(0, std::memory_order_relaxed);
        return true;
    }

    void Renderer::copyFramebuffer(Framebuffer *source, Framebuffer *destination, const i32 (&sourceRect)[4],
                                   const i32 (&destinationRect)[4], bool linear) {
        // a copy that reads or writes the picture being drawn straight into the window
        // bring the picture up to date and draw into it again from here on, like a texture read of it does
        // (directResolve)
        if (direct && (source == direct || destination == direct)) detachDirect();
        DrawTarget *from = source ? static_cast<DrawTarget *>(source) : surface.get();
        DrawTarget *to = destination ? static_cast<DrawTarget *>(destination) : surface.get();
        if (from == to) return;
        if (gradeTarget && source && destination && destination != gradeTarget)
            destination->texture.finished = source == gradeTarget || source->texture.finished;
        ensureRecording();
        // also applies a clear still waiting for the bound target
        endPass();
        if (to == surface.get() && retainedSlot >= 0) detachDirect();
        struct Side {
            VkImage image;
            VkImageLayout layout;
            bool window;
            i32 height;
        };
        auto side = [&](DrawTarget *drawTarget, bool write) -> std::optional<Side> {
            if (drawTarget == surface.get()) {
                if (write ? !surface->acquireImage() : surface->imageIndex < 0) return std::nullopt;
                return Side{surface->image(), surface->layout(), true, static_cast<i32>(surface->height())};
            }
            auto *framebuffer = static_cast<Framebuffer *>(drawTarget);
            if (!framebuffer->color) return std::nullopt;
            return Side{framebuffer->color->handle, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL, false,
                        static_cast<i32>(framebuffer->height())};
        };
        std::optional<Side> read = side(from, false), write = side(to, true);
        if (!read || !write) return;
        // OpenGL counts rows from the bottom
        // the window's image is stored top down, and framebuffers bottom up
        auto offsets = [](const Side &at, const i32 (&rect)[4], VkOffset3D (&out)[2]) {
            out[0] = {.x = rect[0], .y = at.window ? at.height - rect[1] : rect[1], .z = 0};
            out[1] = {.x = rect[2], .y = at.window ? at.height - rect[3] : rect[3], .z = 1};
        };
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.dstSubresource = region.srcSubresource;
        offsets(*read, sourceRect, region.srcOffsets);
        offsets(*write, destinationRect, region.dstOffsets);
        imageBarrier(main, read->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, read->layout, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, write->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, write->layout, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        vkCmdBlitImage(main, read->image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, write->image,
                       VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region, linear ? VK_FILTER_LINEAR : VK_FILTER_NEAREST);
        imageBarrier(main, read->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, read->layout);
        imageBarrier(main, write->image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, write->layout);
        if (write->window) surface->markWritten();
    }

    bool Renderer::blitToSurface(Framebuffer *source, u32 width, u32 height) {
        frameBlits++;
        if (source && source == direct) {
            // already drawn into the window
            directNext = source;
            // only the private intermediate remains accessible after presentation, so a swapchain or an explicit
            // capture interval copies right away
            if (retainDirect && presenter->retainsFrame && !externalPass &&
                !directBlocked.load(std::memory_order_relaxed)) {
                endPass();
                if (source == direct && surface->imageIndex >= 0) retainedSlot = surface->imageIndex;
            } else if (prof::now() - directKeptAt >= directKeepNanos) {
                directCopyBack();
            }
            // a pending window clear may have detached the picture in endPass(), in which case this blit still has to
            // draw it over the clear
            if (source == direct) return true;
        }
        if (target != surface.get() || !source || !source->color || !surface->blitTarget()) return false;
        ensureRecording();
        // the copy replaces the whole window, so a color clear that is still waiting has nothing left to clear
        if (!passActive && !externalPass) pendingClear &= ~CLEAR_COLOR;
        endPass();
        if (retainedSlot >= 0) detachDirect();
        if (!surface->acquireImage()) return true;
        width = surface->width();
        height = surface->height();
        VkImage destination = surface->image();
        VkImage image = source->color->handle;
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL,
                     VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL);
        imageBarrier(main, destination, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_UNDEFINED,
                     VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL);
        auto sourceWidth = static_cast<i32>(source->width()), sourceHeight = static_cast<i32>(source->height());
        VkImageBlit region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.srcOffsets[0] = {.x = 0, .y = 0, .z = 0};
        region.srcOffsets[1] = {.x = sourceWidth, .y = sourceHeight, .z = 1};
        region.dstSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.dstOffsets[0] = {.x = 0, .y = static_cast<i32>(height), .z = 0};
        region.dstOffsets[1] = {.x = static_cast<i32>(width), .y = 0, .z = 1};
        bool scaled = source->width() != width || source->height() != height;
        vkCmdBlitImage(main, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, destination,
                       VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1, &region, scaled ? VK_FILTER_LINEAR : VK_FILTER_NEAREST);
        imageBarrier(main, image, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                     VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
        imageBarrier(main, destination, VK_IMAGE_ASPECT_COLOR_BIT, 1, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                     surface->layout());
        surface->markWritten();
        if (!scaled && surface->readSource() && &source->pass == offscreenDepthPass.get()) directNext = source;
        return true;
    }

    VkViewport Renderer::currentViewport() const {
        // the finished picture always fills the window, which can be larger than the game's own size
        if (target == surface.get() && state.programKind == 3 && state.programValues[0] >= 7.0f)
            return {0.0f, 0.0f, static_cast<float>(target->width()), static_cast<float>(target->height()), 0.0f, 1.0f};
        const i32 width = std::max(state.viewportWidth, 1), height = std::max(state.viewportHeight, 1);
        const i32 y = target->pass.flipY() ? static_cast<i32>(target->height()) - (state.viewportY + height)
                                           : state.viewportY;
        return {static_cast<float>(state.viewportX), static_cast<float>(y), static_cast<float>(width),
                static_cast<float>(height), 0.0f, 1.0f};
    }

    VkRect2D Renderer::currentScissor() const {
        i32 targetWidth = static_cast<i32>(target->width());
        i32 targetHeight = static_cast<i32>(target->height());
        if (!state.scissorTest) {
            return {.offset = {.x = 0, .y = 0}, .extent = {.width = target->width(), .height = target->height()}};
        }
        i32 y = target->pass.flipY() ? targetHeight - (state.scissorY + state.scissorHeight) : state.scissorY;
        i32 left = clamp(state.scissorX, 0, targetWidth);
        i32 top = clamp(y, 0, targetHeight);
        i32 right = clamp(state.scissorX + state.scissorWidth, left, targetWidth);
        i32 bottom = clamp(y + state.scissorHeight, top, targetHeight);
        return {.offset = {.x = left, .y = top},
                .extent = {.width = static_cast<u32>(right - left), .height = static_cast<u32>(bottom - top)}};
    }

    void Renderer::zone(int kind) {
        if (!prof::enabled || !recording || !frame->zones || kind == zoneKind) return;
        if (frame->zoneCount >= FrameResources::ZONE_CAPACITY) return;
        vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->zones, frame->zoneCount);
        frame->zoneKinds[frame->zoneCount++] = static_cast<u8>(zoneKind);
        zoneKind = kind;
    }

    void Renderer::present(VkExtent2D extent) {
        ensureRecording();
        if (externalPass && std::getenv("ASTATINE_PASS_DEBUG")) log::warn("present while a shader pack pass is open");
        // the window's depth does not outlive the frame, so clearing it now would be a pass for nothing
        if (target == surface.get() && !passActive && !externalPass) pendingClear &= ~CLEAR_DEPTH;
        heldClear = 0;
        endPass();
        if (motionBlur) motionBlur->cancel();
        updateDirect();
        bool acquired = surface->imageIndex >= 0;
        SubmitSync sync;
        surface->sync(sync, main, true);
        submitWhy = "present";
        frame->inputNanos = inputRead[framesPresented.load(std::memory_order_relaxed) % INPUT_READS].load(std::memory_order_relaxed);
        submit(sync);
        if (acquired) {
            delays::Scope display(delays::Handoff);
            prof::Scope timed(prof::QUEUE_PRESENT);
            waiting([this] { surface->present(); });
        }
        endBlurSource();
        surface->endFrame(extent);
        frameIndex = (frameIndex + 1) % FRAMES;
        frameStarts = true;
        const u64 ended = prof::now();
        if (lastFrameEnd) frameNanos = (frameNanos * 7 + (ended - lastFrameEnd)) / 8;
        lastFrameEnd = ended;
        if (inputHold.active()) {
            // the game waits for this (see InputHold), when the GPU has only the frame just handed over left to draw
            prof::Scope timed(prof::FENCE_WAIT);
            waiting([this] { frames[(frameIndex + FRAMES - 2) % FRAMES]->waitComplete("the frame before the last"); });
        }
    }

    void Renderer::flush() {
        if (!recording) return;
        prof::Scope flushTimed(prof::MID_FLUSH);
        bool resume = externalPass && externalResume;
        SubmitSync sync;
        surface->sync(sync, main, false);
        try {
            submit(sync);
            frame->await();
            beginRecording();
        } catch (const std::exception &e) {
            if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("flush: starting to record again failed: %s", e.what());
            throw;
        } catch (...) {
            if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("flush: starting to record again failed (non-std exception)");
            throw;
        }
        if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("flush: recording again, resume=%d externalPass=%d", resume ? 1 : 0, externalPass ? 1 : 0);
        if (resume) {
            if (std::getenv("ASTATINE_PASS_DEBUG")) log::warn("shader pack pass resumed after a mid-frame submit");
            forgetBindings();
            externalResume(main);
        }
    }

    void Renderer::ensureRecording() {
        if (!recording) beginRecording();
    }

    VkCommandBuffer Renderer::setupCommands() {
        ensureRecording();
        return setup;
    }

    VkCommandBuffer Renderer::transferCommands() {
        ensureRecording();
        if (!frame->transfer) {
            markSetupTransfers();
            return setup;
        }
        if (!frame->transferRecording) {
            VkCommandBufferBeginInfo info{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
            info.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
            check(vkBeginCommandBuffer(frame->transfer, &info), "vkBeginCommandBuffer");
            frame->transferRecording = true;
        }
        return frame->transfer;
    }

    void Renderer::beginRecording() {
        frame = frames[frameIndex].get();
        if (frameStarts) {
            frameStarts = false;
            waiting([this] {
                pacer.wait([this] {
                    const FrameResources &previous = *frames[(frameIndex + FRAMES - 1) % FRAMES];
                    return vkGetFenceStatus(contextValue->device->handle, previous.fence) == VK_NOT_READY;
                });
            });
        }
        {
            prof::Scope timed(prof::FENCE_WAIT);
            waiting([this] {
                frame->await();

                // hold the frames three back, two back and one back, of which all but the newest are waited for
                if (frameNanos > LOW_DELAY_NANOS)
                    for (u32 ahead = 1; ahead + 1 < FRAMES; ahead++)
                        frames[(frameIndex + ahead) % FRAMES]->waitComplete("an earlier frame");
            });
        }
        for (Readback &slot: readbacks) {
            if (!slot.pending || slot.frame != frameIndex) continue;
            slot.pending = false;
            slot.arrived.store(slot.ticket, std::memory_order_release);
        }
        frame->reset();
        stream->begin(frameIndex);
        records->begin(frameIndex);
        sections->begin(frameIndex);
        environments->begin(frameIndex);
        setup = frame->setup;
        main = frame->main;
        surface->acquireSemaphore = frame->imageAvailable;
        VkCommandBufferBeginInfo info{VK_STRUCTURE_TYPE_COMMAND_BUFFER_BEGIN_INFO};
        info.flags = VK_COMMAND_BUFFER_USAGE_ONE_TIME_SUBMIT_BIT;
        check(vkBeginCommandBuffer(setup, &info), "vkBeginCommandBuffer");
        check(vkBeginCommandBuffer(main, &info), "vkBeginCommandBuffer");
        if (frame->timestamps) {
            vkCmdResetQueryPool(setup, frame->timestamps, 0, 2);
            vkCmdWriteTimestamp(setup, VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT, frame->timestamps, 0);
        }
        if (frame->zones) {
            vkCmdResetQueryPool(setup, frame->zones, 0, FrameResources::ZONE_CAPACITY);
            vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->zones, 0);
            frame->zoneCount = 1;
            zoneKind = prof::ZONE_OTHER;
        }
        recording = true;
        serial++;
        fixedSetsBound = true;
        boundPipeline = VK_NULL_HANDLE;
        recordIndex = -1;
        boundSets[0] = boundSets[1] = 0;
        boundVertexBuffers[0] = boundVertexBuffers[1] = VK_NULL_HANDLE;
        boundIndexBuffer = VK_NULL_HANDLE;
        boundIndexOffset = ~0ull;
        batchCount = 0;
        batchSource = nullptr;
        state.dirty = RenderState::ALL;
        Context &context = *contextValue;
        vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 0, 1, &frameSet, 0,
                                nullptr);
        if (context.textures->bindless()) {
            VkDescriptorSet set = static_cast<BindlessTextureTable *>(context.textures.get())->set;
            vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 1, 1, &set, 0,
                                    nullptr);
        }
        pushGrade();
    }

    void Renderer::submit(const SubmitSync &submitted) {
        prof::Scope timed(prof::SUBMIT);
        auto prepare = delays::stamp();
        submissions++;
        endPass();
        if (externalPass && std::getenv("ASTATINE_PASS_DEBUG"))
            log::warn("submit %llu (%s) with a shader pack pass open, resume %s", (unsigned long long) submissions, submitWhy, externalResume ? "set" : "missing");
        if (externalPass && externalResume) vkCmdEndRenderPass(main);
        finishSetup();
        SubmitSync sync = submitted;
        if (frame->transferRecording) {
            check(vkEndCommandBuffer(frame->transfer), "vkEndCommandBuffer");
            VkSubmitInfo transferInfo{VK_STRUCTURE_TYPE_SUBMIT_INFO};
            transferInfo.commandBufferCount = 1;
            transferInfo.pCommandBuffers = &frame->transfer;
            transferInfo.signalSemaphoreCount = 1;
            transferInfo.pSignalSemaphores = &frame->transferDone;
            prof::Scope transferTimed(prof::TRANSFER_SUBMIT);
            check(vkQueueSubmit(contextValue->device->transferQueue, 1, &transferInfo, VK_NULL_HANDLE),
                  "vkQueueSubmit");
            frame->transferRecording = false;
            sync.wait(frame->transferDone, VK_PIPELINE_STAGE_VERTEX_INPUT_BIT);
        }
        if (frame->zones && frame->zoneCount < FrameResources::ZONE_CAPACITY) {
            vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->zones, frame->zoneCount);
            frame->zoneKinds[frame->zoneCount++] = static_cast<u8>(zoneKind);
            frame->zoned = true;
        }
        if (frame->timestamps) {
            vkCmdWriteTimestamp(main, VK_PIPELINE_STAGE_BOTTOM_OF_PIPE_BIT, frame->timestamps, 1);
            frame->timed = true;
        }
        check(vkEndCommandBuffer(setup), "vkEndCommandBuffer");
        check(vkEndCommandBuffer(main), "vkEndCommandBuffer");
        VkCommandBuffer buffers[2] = {setup, main};
        VkSubmitInfo info{VK_STRUCTURE_TYPE_SUBMIT_INFO};
        info.commandBufferCount = 2;
        info.pCommandBuffers = buffers;
        info.waitSemaphoreCount = sync.waitCount;
        info.pWaitSemaphores = sync.waits;
        info.pWaitDstStageMask = sync.waitStages;
        info.signalSemaphoreCount = sync.signalCount;
        info.pSignalSemaphores = sync.signals;
        VkTimelineSemaphoreSubmitInfoKHR timeline{.sType = VK_STRUCTURE_TYPE_TIMELINE_SEMAPHORE_SUBMIT_INFO_KHR};
        if (sync.timeline) {
            timeline.waitSemaphoreValueCount = sync.waitCount;
            timeline.pWaitSemaphoreValues = sync.waitValues;
            timeline.signalSemaphoreValueCount = sync.signalCount;
            timeline.pSignalSemaphoreValues = sync.signalValues;
            info.pNext = &timeline;
        }
        delays::record(delays::Prepare, prepare);
        delays::Scope submission(delays::Submit);
        check(vkQueueSubmit(contextValue->device->queue, 1, &info, frame->fence), "vkQueueSubmit");
        if (prof::enabled) frame->submitNanos = prof::now();
        recording = false;
    }

    void Renderer::finishSetup() {
        for (Texture *texture: pendingTextures) {
            GpuImage *image = texture->image;
            if (!image) continue;
            imageBarrier(setup, image->handle, VK_IMAGE_ASPECT_COLOR_BIT, image->levels, texture->layout,
                         VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
            texture->layout = VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL;
        }
        pendingTextures.clear();
        uploadBounds.clear();
        for (GpuImage *image: pendingDepth) {
            imageBarrier(setup, image->handle, image->aspect, 1, VK_IMAGE_LAYOUT_UNDEFINED,
                         VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL);
        }
        pendingDepth.clear();
        if (setupTransfers) {
            VkMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_MEMORY_BARRIER};
            barrier.srcAccessMask = VK_ACCESS_TRANSFER_WRITE_BIT;
            barrier.dstAccessMask = VK_ACCESS_VERTEX_ATTRIBUTE_READ_BIT | VK_ACCESS_INDEX_READ_BIT;
            vkCmdPipelineBarrier(setup, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_VERTEX_INPUT_BIT, 0, 1,
                                 &barrier, 0, nullptr, 0, nullptr);
            setupTransfers = false;
        }
    }

    void Renderer::reserve(u64 bytes, u64 sectionBytes) {
        ensureRecording();
        u64 room = bytes + 64ull * INDIRECT_STRIDE * 4 + 64;
        if (stream->remaining(16) < room || records->remaining(sizeof(DrawRecord)) < sizeof(DrawRecord) * 2 ||
            sections->remaining(sizeof(SectionDraw)) < sectionBytes ||
            environments->remaining(sizeof(EnvironmentBlock)) < sizeof(EnvironmentBlock) * (2 + programBlocks())) {
            submitWhy = stream->remaining(16) < room ? "flush:rings-full(stream)" : records->remaining(sizeof(DrawRecord)) < sizeof(DrawRecord) * 2 ? "flush:rings-full(records)" : sections->remaining(sizeof(SectionDraw)) < sectionBytes ? "flush:rings-full(sections)" : "flush:rings-full(environments)"; flush();
        }
    }

    bool Renderer::prepare(u64 bytes, u64 sectionBytes) {
        reserve(bytes, sectionBytes);
        flushBatch();
        return beginPass();
    }

    u8 *Renderer::stage(u64 bytes, VkBuffer &buffer, u64 &offset) {
        ensureRecording();
        if (bytes <= STREAM_SIZE / 2) {
            if (stream->remaining(16) < bytes) { submitWhy = "flush:stream-full"; flush(); }
            offset = stream->allocate(bytes, 16);
            buffer = stream->handle();
            stagingBuffer = buffer;
            stagingOffset = offset;
            return stream->address(offset);
        }
        Context &context = *contextValue;
        auto *temporary = new GpuBuffer(*context.device, *context.allocator, bytes, VK_BUFFER_USAGE_TRANSFER_SRC_BIT,
                                        VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT | VK_MEMORY_PROPERTY_HOST_COHERENT_BIT);
        defer([temporary] { delete temporary; });
        buffer = temporary->handle;
        offset = 0;
        stagingBuffer = buffer;
        stagingOffset = 0;
        return temporary->mapped();
    }

    bool Renderer::beginPass(bool replaces) {
        if (passActive || externalPass) return true;
        if (target == surface.get() && retainedSlot >= 0) {
            // a new game draw replaces the old picture, while a draw to only the window must keep it
            // handle both cases before acquire can create the surface again
            if (surface->imageIndex >= 0) {
                copyDirectImage(surface->image());
                if (requested != direct) direct = nullptr;
            } else if (requested != direct) {
                detachDirect();
            }
            retainedSlot = -1;
        }
        VkFramebuffer framebuffer = target->framebuffer();
        if (!framebuffer) {
            pendingClear = 0;
            return false;
        }
        bool worldDepth = false, firstWorldPass = false;
        if (motionBlur && motionBlur->drawing(target)) {
            VkFramebuffer readable = motionBlur->framebuffer(*target, firstWorldPass);
            worldDepth = readable != VK_NULL_HANDLE;
            if (worldDepth) framebuffer = readable;
            if (!worldDepth || firstWorldPass) pendingClear |= CLEAR_DEPTH;
        }
        VkAttachmentLoadOp colorLoad = (pendingClear & CLEAR_COLOR) ? VK_ATTACHMENT_LOAD_OP_CLEAR
                                       : replaces ? VK_ATTACHMENT_LOAD_OP_DONT_CARE : target->loadOp();
        VkAttachmentLoadOp depthLoad = (pendingClear & CLEAR_DEPTH) ? VK_ATTACHMENT_LOAD_OP_CLEAR
                                       : worldDepth ? VK_ATTACHMENT_LOAD_OP_LOAD : target->depthLoadOp();
        VkClearValue clearValues[18]{};
        std::memcpy(clearValues[0].color.float32, clearColorValue, sizeof(clearColorValue));
        u32 depthIndex = std::min(target->depthAttachmentIndex(), 17u);
        clearValues[depthIndex].depthStencil = {clearDepthValue, 0};
        VkRenderPassBeginInfo info{.sType = VK_STRUCTURE_TYPE_RENDER_PASS_BEGIN_INFO};
        info.renderPass = target->renderPass(colorLoad, depthLoad);
        info.framebuffer = framebuffer;
        info.renderArea.extent = {.width = target->width(), .height = target->height()};
        info.clearValueCount = depthIndex + 1;
        info.pClearValues = clearValues;
        vkCmdBeginRenderPass(main, &info, VK_SUBPASS_CONTENTS_INLINE);
        target->passStarted(!worldDepth);
        pendingClear = 0;
        passActive = true;
        depthFar = depthLoad == VK_ATTACHMENT_LOAD_OP_CLEAR && clearDepthValue == 1.0f;
        VkRect2D scissor{.offset = {.x = 0, .y = 0}, .extent = {.width = target->width(), .height = target->height()}};
        vkCmdSetScissor(main, 0, 1, &scissor);
        state.dirty |= RenderState::VIEWPORT;
        return true;
    }

    void Renderer::endPass() {
        if (externalPass) {
            flushBatch();
            return;
        }
        if (!passActive && pendingClear != 0) beginPass();
        if (!passActive) return;
        flushBatch();
        releaseHeld();
        vkCmdEndRenderPass(main);
        passActive = false;
    }

    void Renderer::clearAttachments(u32 attachments) const {
        VkClearAttachment clears[2]{};
        u32 count = 0;
        if (attachments & CLEAR_COLOR) {
            clears[count].aspectMask = VK_IMAGE_ASPECT_COLOR_BIT;
            clears[count].colorAttachment = 0;
            std::memcpy(clears[count].clearValue.color.float32, clearColorValue, sizeof(clearColorValue));
            count++;
        }
        if (attachments & CLEAR_DEPTH) {
            clears[count].aspectMask = VK_IMAGE_ASPECT_DEPTH_BIT;
            clears[count].clearValue.depthStencil = {.depth = clearDepthValue, .stencil = 0};
            count++;
        }
        VkClearRect rect{
            .rect = currentScissor(),
            .baseArrayLayer = 0, .layerCount = 1
        };
        vkCmdClearAttachments(main, count, clears, 1, &rect);
    }

    void Renderer::clearMasked() {
        const VertexLayout &layout = layouts.position();
        if (!prepare(48)) return;
        u64 positions = stream->allocate(48, 16);
        constexpr float corners[12] = {-1, -1, 0, 1, -1, 0, -1, 1, 0, 1, 1, 0};
        std::memcpy(stream->address(positions), corners, sizeof(corners));
        EnvironmentBlock *block;
        i32 environment = allocateEnvironment(block);
        std::memset(block, 0, sizeof(EnvironmentBlock));
        constexpr float identity[16] = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0.5f, 0, 0, 0, 0.5f, 1};
        std::memcpy(block->projection, identity, sizeof(identity));
        u64 recordOffset = records->allocate(sizeof(DrawRecord), sizeof(DrawRecord));
        auto *drawRecord = reinterpret_cast<DrawRecord *>(records->address(recordOffset));
        std::memset(drawRecord, 0, sizeof(DrawRecord));
        mat4::identity(drawRecord->modelView);
        std::memcpy(drawRecord->color, clearColorValue, sizeof(clearColorValue));
        drawRecord->textures[3] = environment;
        u64 pipelineKey = key::draw(
            (static_cast<u64>(VK_COMPARE_OP_ALWAYS) << key::COMPARE_SHIFT) | (
                static_cast<u64>(state.colorMaskValue) << key::COLOR_MASK_SHIFT),
            VK_PRIMITIVE_TOPOLOGY_TRIANGLE_STRIP, target->pass.id, layout.id);
        resolveTextures();
        bindPipeline(contextValue->pipelines->get(pipelineKey, layout, target->pass));
        VkViewport viewport{0, 0, static_cast<float>(target->width()), static_cast<float>(target->height()), 0, 1};
        vkCmdSetViewport(main, 0, 1, &viewport);
        VkRect2D scissor = currentScissor();
        vkCmdSetScissor(main, 0, 1, &scissor);
        setVertexBuffers(stream->handle(), positions, VK_NULL_HANDLE, 0);
        vkCmdDraw(main, 4, 1, 0, static_cast<u32>(recordOffset / sizeof(DrawRecord)));
        state.dirty |= RenderState::VIEWPORT | RenderState::LINE_WIDTH |
                RenderState::DEPTH_BIAS;
    }

    u64 Renderer::writeIndices(u64 bytes) const {
        if (bytes == 0) return 0;
        u64 offset = stream->allocate(bytes, 4);
        plan.generate(reinterpret_cast<u32 *>(stream->address(offset)));
        return offset;
    }

    void Renderer::useFixedSets() {
        if (!fixedSetsBound) bindFixedSets();
    }

    void Renderer::bindFixedSets() {
        Context &context = *contextValue;
        flushBatch();
        vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 0, 1, &frameSet, 0,
                                nullptr);
        if (context.textures->bindless()) {
            VkDescriptorSet set = static_cast<BindlessTextureTable *>(context.textures.get())->set;
            vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 1, 1, &set, 0,
                                    nullptr);
        }
        pushGrade();
        boundSets[0] = boundSets[1] = 0;
        fixedSetsBound = true;
    }

    void Renderer::forgetBindings() {
        boundPipeline = VK_NULL_HANDLE;
        boundVertexBuffers[0] = boundVertexBuffers[1] = VK_NULL_HANDLE;
        boundIndexBuffer = VK_NULL_HANDLE;
        boundIndexOffset = ~0ull;
        fixedSetsBound = false;
        state.dirty |= RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS;
    }

    void Renderer::bindFramebufferTarget(Framebuffer *framebuffer) {
        DrawTarget *next = framebuffer ? static_cast<DrawTarget *>(framebuffer) : surface.get();
        if (next == target) return;
        holdSurfaceClear();
        endPass();
        target = next;
        restoreSurfaceClear();
        state.dirty |= RenderState::VIEWPORT | RenderState::ENVIRONMENT;
    }

    bool Renderer::bindState(const VertexLayout &layout, u32 topology) {
        Context &context = *contextValue;
        if (state.dirty & RenderState::TEXTURES) resolveTextures();
        if (state.dirty & RenderState::ENVIRONMENT) {
            EnvironmentBlock *block;
            currentEnvironment = allocateEnvironment(block, programBlocks());
            writeEnvironment(block, !externalPass && target->pass.flipY());
            writeProgramData(block, !externalPass && target->pass.flipY());
            recordIndex = -1;
            state.dirty &= ~RenderState::ENVIRONMENT;
        }
        if (externalPass) {
            flushBatch();
            return true;
        }
        if (!held.empty() && !coversHeld()) releaseHeld();
        if (key::has(state.pipelineState(), key::DEPTH_WRITE)) depthFar = false;
        u64 pipelineState = state.pipelineState();
        i32 layerPaint = 0;
        if (terrainLayer >= 0 && context.textures->bindless() && painting()) {
            constexpr u64 SOURCE = 31ull << key::SOURCE_COLOR_SHIFT;
            layerPaint = 1;
            if (key::has(pipelineState, key::BLEND) &&
                key::field(pipelineState, key::SOURCE_COLOR_SHIFT, 5) == VK_BLEND_FACTOR_SRC_ALPHA) {
                // the shader multiplies
                layerPaint = 2;
                pipelineState = (pipelineState & ~SOURCE) | (static_cast<u64>(VK_BLEND_FACTOR_ONE) << key::SOURCE_COLOR_SHIFT);
            }
        }
        u64 pipelineKey = key::draw(pipelineState, topology, target->pass.id, layout.id);
        bindPipeline(context.pipelines->get(pipelineKey, layout, target->pass));
        useFixedSets();
        if (terrainLayer >= 0 && context.textures->bindless()) {
            const TerrainLayer values{{state.fogColorValue[0], state.fogColorValue[1], state.fogColorValue[2]}, state.alphaReference,
                                      static_cast<i32>(textureHandles[0]), state.alphaTest ? state.alphaFunctionValue - gl::NEVER : 7, layerPaint};
            vkCmdPushConstants(main, context.pipelines->layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(values), &values);
        }
        if (state.dirty & RenderState::VIEWPORT) {
            flushBatch();
            VkViewport viewport = currentViewport();
            vkCmdSetViewport(main, 0, 1, &viewport);
            VkRect2D scissor = currentScissor();
            vkCmdSetScissor(main, 0, 1, &scissor);
        }
        if (state.dirty & RenderState::LINE_WIDTH) {
            flushBatch();
            Device &device = *context.device;
            vkCmdSetLineWidth(main, device.wideLines ? clamp(state.lineWidthValue, 1.0f, device.lineWidthMax) : 1.0f);
        }
        if (state.dirty & RenderState::DEPTH_BIAS) {
            flushBatch();
            vkCmdSetDepthBias(main, state.offsetUnits, 0.0f, state.offsetFactor);
        }
        state.dirty &= ~(RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS |
                         RenderState::PIPELINE);
        return true;
    }

    void Renderer::resolveTextures() {
        Context &context = *contextValue;
        u32 flags = 0;

        bool custom = state.customProgramValue != 0 && context.textures->bindless();
        int units = custom ? 6 : 2;
        for (int unit = 0; unit < units; unit++) {
            if (Texture *texture = state.boundTexture(unit);
                texture && (custom || state.textureEnabled(unit)) && texture->complete()) {
                texture->usedSerial = serial;
                if (unit < 2) flags |= (1u << unit) | (texture->clampFlags() << (2 + unit * 2));
                textureHandles[unit] = texture->handle();
            } else {
                textureHandles[unit] = fallback->handle();
            }
        }
        if (blurSource != Texture::EMPTY &&
            (&target->pass == offscreenFloatPass.get() || &target->pass == offscreenTenBitPass.get())) {
            textureHandles[0] = blurSource;
            // BLUR_FLIP_Y in program.frag
            if (blurFlipY) flags |= 1u << 14;
        }
        textureFlags = flags;
        recordIndex = -1;
        state.dirty &= ~RenderState::TEXTURES;
        if (!context.textures->bindless() && (boundSets[0] != textureHandles[0] || boundSets[1] != textureHandles[1])) {
            flushBatch();
            boundSets[0] = textureHandles[0];
            boundSets[1] = textureHandles[1];
            VkDescriptorSet sets[2] = {
                reinterpret_cast<VkDescriptorSet>(textureHandles[0]),
                reinterpret_cast<VkDescriptorSet>(textureHandles[1])
            };
            vkCmdBindDescriptorSets(main, VK_PIPELINE_BIND_POINT_GRAPHICS, context.pipelines->layout, 1, 2, sets, 0,
                                    nullptr);
        }
    }

    u32 Renderer::record() {
        i32 blend[4] = {0, 0, 0, 0};
        if (state.blending() && externalPass) state.blendFactors(blend);
        bool fogOff = irisFogOff && externalPass;
        i32 stage = externalPass ? irisRenderStage : 0;
        bool blendChanged = std::memcmp(blend, recordBlend, sizeof(blend)) != 0 || fogOff != recordFogOff || stage != recordStage;
        const u32 painted = gradeTarget ? paint() : 0;
        if (recordIndex >= 0 && !blendChanged && painted == recordPaint && !(state.dirty & RenderState::TRANSFORM)) return static_cast<u32>(recordIndex);
        markFinished();
        recordPaint = painted;
        std::memcpy(recordBlend, blend, sizeof(blend));
        recordFogOff = fogOff;
        recordStage = stage;
        u64 offset = records->allocate(sizeof(DrawRecord), sizeof(DrawRecord));
        bool bindless = contextValue->textures->bindless();
        writeRecord(reinterpret_cast<DrawRecord *>(records->address(offset)), textureFlags | painted << 15 | (fogOff ? FOG_OFF_FLAG : 0u),
                    bindless ? static_cast<i32>(textureHandles[0]) : 0,
                    bindless ? static_cast<i32>(textureHandles[1]) : 0);
        recordIndex = static_cast<i64>(offset / sizeof(DrawRecord));
        state.dirty &= ~RenderState::TRANSFORM;
        return static_cast<u32>(recordIndex);
    }

    i32 Renderer::allocateEnvironment(EnvironmentBlock *&block, u32 extraBlocks) {
        u64 offset = environments->allocate(sizeof(EnvironmentBlock) * (1 + extraBlocks), sizeof(EnvironmentBlock));
        block = reinterpret_cast<EnvironmentBlock *>(environments->address(offset));
        return static_cast<i32>(offset / sizeof(EnvironmentBlock));
    }

    void Renderer::bindPipeline(VkPipeline pipeline) {
        if (pipeline == boundPipeline) return;
        flushBatch();
        vkCmdBindPipeline(main, VK_PIPELINE_BIND_POINT_GRAPHICS, pipeline);
        boundPipeline = pipeline;
    }

    void Renderer::bindMesh(const GeometryPool *pool) {
        if (pool->positions) {
            setVertexBuffers(pool->positions->handle, 0, pool->attributes ? pool->attributes->handle : VK_NULL_HANDLE,
                             0);
        } else {
            setVertexBuffers(pool->attributes->handle, 0, VK_NULL_HANDLE, 0);
        }
    }

    void Renderer::setVertexBuffers(VkBuffer first, u64 firstOffset, VkBuffer second, u64 secondOffset) {
        u32 count = second ? 2 : 1;
        if (boundVertexBuffers[0] == first && boundVertexOffsets[0] == firstOffset &&
            (count == 1 || (boundVertexBuffers[1] == second && boundVertexOffsets[1] == secondOffset))) {
            return;
        }
        flushBatch();
        VkBuffer buffers[2] = {first, second};
        VkDeviceSize offsets[2] = {firstOffset, secondOffset};
        vkCmdBindVertexBuffers(main, 0, count, buffers, offsets);
        boundVertexBuffers[0] = first;
        boundVertexOffsets[0] = firstOffset;
        boundVertexBuffers[1] = second;
        boundVertexOffsets[1] = secondOffset;
    }

    void Renderer::bindIndices(VkBuffer buffer, u64 offset) {
        if (boundIndexBuffer == buffer && boundIndexOffset == offset) return;
        vkCmdBindIndexBuffer(main, buffer, offset, VK_INDEX_TYPE_UINT32);
        boundIndexBuffer = buffer;
        boundIndexOffset = offset;
    }

    void Renderer::bindQuadIndices(bool flat) {
        bindIndices(quadIndices->handle, flat ? u64(MAX_QUADS) * 6 * 4 : 0);
    }

    void Renderer::issue(u32 drawRecord, u32 firstVertex, VkBuffer indexBuffer, u64 indexOffset) {
        switch (plan.indexing) {
            case PrimitivePlan::DIRECT:
                vkCmdDraw(main, plan.vertexCount, 1, firstVertex, drawRecord);
                break;
            case PrimitivePlan::GENERATED:
                bindIndices(indexBuffer, indexOffset);
                vkCmdDrawIndexed(main, plan.indexCount, 1, 0, static_cast<i32>(firstVertex), drawRecord);
                break;
            default: {
                bindQuadIndices(state.flatShading);
                u32 quads = plan.vertexCount / 4;
                for (u32 quad = 0; quad < quads;) {
                    u32 run = std::min(MAX_QUADS, quads - quad);
                    vkCmdDrawIndexed(main, run * 6, 1, 0, static_cast<i32>(firstVertex + quad * 4), drawRecord);
                    quad += run;
                }
                break;
            }
        }
    }

    void Renderer::beginCapture() {
        ensureRecording();
        flushBatch();
        releaseHeld();
        // entities follow
        depthFar = false;
        capturing = !externalPass && contextValue->textures->bindless();
        captureLevel = state.modelView.level();
    }

    void Renderer::endCapture() {
        if (!capturing) return;
        flushBatch();
        capturing = false;
    }

    // draws that can be grouped by pipeline without changing the picture: solid ones where the nearest wins,
    // the glint and hurt tint after them, which only touch pixels at the depth of their own model, and the shadows on
    // the ground last, which whatever stands in front of them hides either way
    // anything else (name tags, translucent parts) keeps its place, and what came before it is drawn first
    bool Renderer::capturable(bool immediate) {
        if (!capturing || externalPass) return false;
        u64 pipeline = state.pipelineState();
        u32 compare = key::field(pipeline, key::COMPARE_SHIFT, 3);
        bool depth = key::has(pipeline, key::DEPTH_TEST), write = key::has(pipeline, key::DEPTH_WRITE);
        bool nearest = compare == VK_COMPARE_OP_LESS || compare == VK_COMPARE_OP_LESS_OR_EQUAL;
        bool solid = !key::has(pipeline, key::BLEND | key::LOGIC_OP) && key::field(pipeline, key::COLOR_MASK_SHIFT, 4) == 15;
        if (depth && (write ? nearest && solid : compare == VK_COMPARE_OP_EQUAL || (immediate && nearest))) return true;
        if (!packets.empty()) flushBatch();
        return false;
    }

    Renderer::DynamicState Renderer::currentDynamicState() const {
        DynamicState dynamic{};
        dynamic.viewport = currentViewport();
        dynamic.scissor = currentScissor();
        Device &device = *contextValue->device;
        dynamic.lineWidth = device.wideLines ? clamp(state.lineWidthValue, 1.0f, device.lineWidthMax) : 1.0f;
        dynamic.biasUnits = state.offsetUnits;
        dynamic.biasFactor = state.offsetFactor;
        return dynamic;
    }

    void Renderer::capture(const VertexLayout &layout, u32 topology, VkBuffer first, u64 firstOffset, VkBuffer second,
                           u64 secondOffset, u32 firstVertex, u32 vertices, bool flat) {
        Context &context = *contextValue;
        if (state.dirty & RenderState::TEXTURES) resolveTextures();
        if (state.dirty & RenderState::ENVIRONMENT) {
            EnvironmentBlock *block;
            currentEnvironment = allocateEnvironment(block, programBlocks());
            writeEnvironment(block, target->pass.flipY());
            writeProgramData(block, target->pass.flipY());
            recordIndex = -1;
            state.dirty &= ~RenderState::ENVIRONMENT;
        }
        u64 pipelineState = state.pipelineState();
        VkPipeline pipeline = context.pipelines->get(key::draw(pipelineState, topology, target->pass.id, layout.id), layout,
                                                     target->pass);
        constexpr u32 DYNAMIC = RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS;
        if (dynamicStates.empty() || (state.dirty & DYNAMIC)) {
            DynamicState dynamic = currentDynamicState();
            if (dynamicStates.empty() || std::memcmp(&dynamicStates.back(), &dynamic, sizeof(DynamicState)) != 0) {
                dynamicStates.push_back(dynamic);
            }
        }
        state.dirty &= ~(DYNAMIC | RenderState::PIPELINE);
        u32 drawRecord = record();
        u32 compare = static_cast<u32>(pipelineState >> key::COMPARE_SHIFT) & 7;
        bool ordered = (pipelineState & (key::BLEND | key::LOGIC_OP)) != 0 ||
                       (pipelineState & key::DEPTH_TEST) == 0 || (pipelineState & key::DEPTH_WRITE) == 0 ||
                       compare == static_cast<u32>(0x0202 - gl::NEVER);
        u32 dynamicIndex = static_cast<u32>(dynamicStates.size() - 1);
        const float *entity = state.modelView.at(std::min(captureLevel + 1, state.modelView.level()));
        const float distance = entity[12] * entity[12] + entity[13] * entity[13] + entity[14] * entity[14];
        u32 quads = vertices / 4;
        for (u32 quad = 0; quad < quads;) {
            u32 run = std::min(MAX_QUADS, quads - quad);
            packets.push_back({
                pipeline, {first, second}, {firstOffset, second ? secondOffset : 0}, run * 6, firstVertex + quad * 4,
                drawRecord, dynamicIndex, flat, ordered, ordered && compare != VK_COMPARE_OP_EQUAL, distance
            });
            quad += run;
        }
    }

    void Renderer::emitPackets() {
        emitting = true;
        submitBatch();
        u32 count = static_cast<u32>(packets.size());
        packetOrder.clear();
        for (u32 i = 0; i < count; i++) {
            if (!packets[i].ordered) packetOrder.push_back(i);
        }
        std::stable_sort(packetOrder.begin(), packetOrder.end(), [this](u32 left, u32 right) {
            const Packet &a = packets[left];
            const Packet &b = packets[right];
            auto handle = [](auto value) { return reinterpret_cast<std::uintptr_t>(value); };
            if (a.pipeline != b.pipeline) return handle(a.pipeline) < handle(b.pipeline);
            if (a.dynamic != b.dynamic) return a.dynamic < b.dynamic;
            // the nearest first, so that what it hides costs the GPU nothing
            if (a.distance != b.distance) return a.distance < b.distance;
            if (a.buffers[0] != b.buffers[0]) return handle(a.buffers[0]) < handle(b.buffers[0]);
            if (a.offsets[0] != b.offsets[0]) return a.offsets[0] < b.offsets[0];
            if (a.buffers[1] != b.buffers[1]) return handle(a.buffers[1]) < handle(b.buffers[1]);
            if (a.offsets[1] != b.offsets[1]) return a.offsets[1] < b.offsets[1];
            return a.flat < b.flat;
        });
        for (bool ground: {false, true}) {
            for (u32 i = 0; i < count; i++) {
                if (packets[i].ordered && packets[i].ground == ground) packetOrder.push_back(i);
            }
        }
        u32 boundDynamic = ~0u;
        for (u32 index: packetOrder) {
            const Packet &packet = packets[index];
            if (packet.pipeline != boundPipeline) {
                submitBatch();
                vkCmdBindPipeline(main, VK_PIPELINE_BIND_POINT_GRAPHICS, packet.pipeline);
                boundPipeline = packet.pipeline;
                useFixedSets();
            }
            if (packet.dynamic != boundDynamic) {
                submitBatch();
                const DynamicState &dynamic = dynamicStates[packet.dynamic];
                vkCmdSetViewport(main, 0, 1, &dynamic.viewport);
                vkCmdSetScissor(main, 0, 1, &dynamic.scissor);
                vkCmdSetLineWidth(main, dynamic.lineWidth);
                vkCmdSetDepthBias(main, dynamic.biasUnits, 0.0f, dynamic.biasFactor);
                boundDynamic = packet.dynamic;
            }
            u32 bufferCount = packet.buffers[1] ? 2 : 1;
            if (boundVertexBuffers[0] != packet.buffers[0] || boundVertexOffsets[0] != packet.offsets[0] ||
                (bufferCount == 2 && (boundVertexBuffers[1] != packet.buffers[1] ||
                                      boundVertexOffsets[1] != packet.offsets[1]))) {
                submitBatch();
                VkDeviceSize offsets[2] = {packet.offsets[0], packet.offsets[1]};
                vkCmdBindVertexBuffers(main, 0, bufferCount, packet.buffers, offsets);
                boundVertexBuffers[0] = packet.buffers[0];
                boundVertexOffsets[0] = packet.offsets[0];
                boundVertexBuffers[1] = packet.buffers[1];
                boundVertexOffsets[1] = packet.offsets[1];
            }
            if (batchCount > 0 && batchFlat != packet.flat) submitBatch();
            if (batchCount == BATCH_SIZE) submitBatch();
            batchFlat = packet.flat;
            batchIndexCounts[batchCount] = packet.indexCount;
            batchVertexOffsets[batchCount] = packet.vertexOffset;
            batchRecords[batchCount] = packet.record;
            batchCount++;
        }
        submitBatch();
        packets.clear();
        dynamicStates.clear();
        batchSource = nullptr;
        state.dirty |= RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS;
        emitting = false;
    }

    void Renderer::flushBatch() {
        if (!packets.empty() && !emitting) emitPackets();
        submitBatch();
    }

    void Renderer::submitBatch() {
        u32 count = batchCount;
        if (count == 0) return;
        batchCount = 0;
        bindQuadIndices(batchFlat);
        Device &device = *contextValue->device;
        u64 offset = device.multiDrawIndirect && count > 1
                         ? stream->allocate(static_cast<u64>(count) * INDIRECT_STRIDE, 4)
                         : FrameStream::FAILED;
        if (offset == FrameStream::FAILED) {
            for (u32 i = 0; i < count; i++) {
                vkCmdDrawIndexed(main, batchIndexCounts[i], 1, 0, static_cast<i32>(batchVertexOffsets[i]),
                                 batchRecords[i]);
            }
            return;
        }
        auto *commands = reinterpret_cast<VkDrawIndexedIndirectCommand *>(stream->address(offset));
        for (u32 i = 0; i < count; i++) {
            commands[i] = {batchIndexCounts[i], 1, 0, static_cast<i32>(batchVertexOffsets[i]), batchRecords[i]};
        }
        for (u32 first = 0; first < count;) {
            u32 draws = std::min(count - first, device.maxDrawIndirectCount);
            vkCmdDrawIndexedIndirect(main, stream->handle(), offset + static_cast<u64>(first) * INDIRECT_STRIDE, draws,
                                     INDIRECT_STRIDE);
            first += draws;
        }
    }

    // the solid terrain layers can be drawn before what is held, as they replace every pixel they touch or leave it
    // alone
    bool Renderer::coversHeld() {
        if (terrainLayer < 0 || terrainLayer >= static_cast<i32>(terrain::TRANSLUCENT)) return false;
        const u64 pipeline = state.pipelineState();
        const u32 compare = key::field(pipeline, key::COMPARE_SHIFT, 3);
        return key::has(pipeline, key::DEPTH_TEST) && key::has(pipeline, key::DEPTH_WRITE) &&
               !key::has(pipeline, key::BLEND | key::LOGIC_OP) && key::field(pipeline, key::COLOR_MASK_SHIFT, 4) == 15 &&
               (compare == VK_COMPARE_OP_LESS || compare == VK_COMPARE_OP_LESS_OR_EQUAL);
    }

    bool Renderer::hold(const VertexLayout &layout, VkBuffer first, u64 firstOffset, VkBuffer second, u64 secondOffset,
                        u32 firstVertex, u64 generatedIndices, bool flat) {
        if (!depthFar || !passActive || externalPass || capturing) return false;
        const u64 pipelineState = state.pipelineState();
        if (!key::has(pipelineState, key::DEPTH_TEST) || key::has(pipelineState, key::DEPTH_WRITE | key::OFFSET_FILL | key::OFFSET_LINE) ||
            key::field(pipelineState, key::COMPARE_SHIFT, 3) != VK_COMPARE_OP_LESS_OR_EQUAL ||
            plan.topology < VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST || state.programKind || state.customProgramValue ||
            !contextValue->textures->bindless()) return false;
        if (state.dirty & RenderState::TEXTURES) resolveTextures();
        if (state.dirty & RenderState::ENVIRONMENT) {
            EnvironmentBlock *block;
            currentEnvironment = allocateEnvironment(block, programBlocks());
            writeEnvironment(block, target->pass.flipY());
            writeProgramData(block, target->pass.flipY());
            recordIndex = -1;
            state.dirty &= ~RenderState::ENVIRONMENT;
        }
        HeldDraw draw{};
        draw.pipeline = contextValue->pipelines->get(key::draw(pipelineState, plan.topology, target->pass.id, layout.id),
                                                     layout, target->pass);
        draw.buffers[0] = first;
        draw.buffers[1] = second;
        draw.offsets[0] = firstOffset;
        draw.offsets[1] = second ? secondOffset : 0;
        draw.first = firstVertex;
        draw.record = record();
        draw.viewport = currentViewport();
        draw.viewport.minDepth = draw.viewport.maxDepth = 1.0f;
        draw.scissor = currentScissor();
        if (plan.indexing != PrimitivePlan::QUADS) {
            const bool generated = plan.indexing == PrimitivePlan::GENERATED;
            draw.indices = generated ? stream->handle() : VK_NULL_HANDLE;
            draw.indexOffset = generatedIndices;
            draw.count = generated ? plan.indexCount : plan.vertexCount;
            held.push_back(draw);
            return true;
        }
        draw.indices = quadIndices->handle;
        draw.indexOffset = flat ? static_cast<u64>(MAX_QUADS) * 6 * 4 : 0;
        for (u32 quad = 0, quads = plan.vertexCount / 4; quad < quads; quad += MAX_QUADS) {
            draw.count = std::min(MAX_QUADS, quads - quad) * 6;
            draw.first = firstVertex + quad * 4;
            held.push_back(draw);
        }
        return true;
    }

    void Renderer::releaseHeld() {
        if (held.empty()) return;
        flushBatch();
        zone(prof::ZONE_IMMEDIATE);
        useFixedSets();
        const HeldDraw *last = nullptr;
        for (const HeldDraw &draw: held) {
            if (draw.pipeline != boundPipeline) {
                vkCmdBindPipeline(main, VK_PIPELINE_BIND_POINT_GRAPHICS, draw.pipeline);
                boundPipeline = draw.pipeline;
            }
            if (!last || std::memcmp(&last->viewport, &draw.viewport, sizeof(VkViewport)) != 0)
                vkCmdSetViewport(main, 0, 1, &draw.viewport);
            if (!last || std::memcmp(&last->scissor, &draw.scissor, sizeof(VkRect2D)) != 0)
                vkCmdSetScissor(main, 0, 1, &draw.scissor);
            if (!last) {
                vkCmdSetDepthBias(main, 0.0f, 0.0f, 0.0f);
                vkCmdSetLineWidth(main, 1.0f);
            }
            setVertexBuffers(draw.buffers[0], draw.offsets[0], draw.buffers[1], draw.offsets[1]);
            if (draw.indices) {
                bindIndices(draw.indices, draw.indexOffset);
                vkCmdDrawIndexed(main, draw.count, 1, 0, static_cast<i32>(draw.first), draw.record);
            } else {
                vkCmdDraw(main, draw.count, 1, draw.first, draw.record);
            }
            last = &draw;
        }
        held.clear();
        batchSource = nullptr;
        state.dirty |= RenderState::VIEWPORT | RenderState::LINE_WIDTH | RenderState::DEPTH_BIAS;
    }

    void Renderer::uploadQuadIndices() {
        u64 bytes = static_cast<u64>(MAX_QUADS) * 6 * 4;
        VkBuffer buffer;
        u64 offset;
        auto *indices = reinterpret_cast<u32 *>(stage(bytes * 2, buffer, offset));
        u32 *flat = indices + MAX_QUADS * 6;
        for (u32 quad = 0; quad < MAX_QUADS; quad++) {
            u32 base = quad * 4;
            u32 *smooth = indices + quad * 6;
            smooth[0] = base;
            smooth[1] = base + 1;
            smooth[2] = base + 2;
            smooth[3] = base;
            smooth[4] = base + 2;
            smooth[5] = base + 3;
            u32 *leading = flat + quad * 6;
            leading[0] = base + 3;
            leading[1] = base;
            leading[2] = base + 1;
            leading[3] = base + 3;
            leading[4] = base + 1;
            leading[5] = base + 2;
        }
        VkBufferCopy region{offset, 0, bytes * 2};
        vkCmdCopyBuffer(setup, buffer, quadIndices->handle, 1, &region);
        setupTransfers = true;
    }

    void Renderer::createFrameSet() {
        Context &context = *contextValue;
        VkDevice device = context.device->handle;
        VkDescriptorPoolSize sizes[1] = {
            {.type = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER, .descriptorCount = 3}
        };
        VkDescriptorPoolCreateInfo poolInfo{.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        poolInfo.maxSets = 1;
        poolInfo.poolSizeCount = 1;
        poolInfo.pPoolSizes = sizes;
        check(vkCreateDescriptorPool(device, &poolInfo, nullptr, &framePool), "vkCreateDescriptorPool");
        VkDescriptorSetAllocateInfo allocateInfo{.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        allocateInfo.descriptorPool = framePool;
        allocateInfo.descriptorSetCount = 1;
        allocateInfo.pSetLayouts = &context.pipelines->frameSetLayout;
        check(vkAllocateDescriptorSets(device, &allocateInfo, &frameSet), "vkAllocateDescriptorSets");
        VkDescriptorBufferInfo environment{.buffer = environments->handle(), .offset = 0, .range = VK_WHOLE_SIZE};
        VkDescriptorBufferInfo draws{.buffer = records->handle(), .offset = 0, .range = VK_WHOLE_SIZE};
        VkDescriptorBufferInfo terrainSections{.buffer = sections->handle(), .offset = 0, .range = VK_WHOLE_SIZE};
        VkWriteDescriptorSet writes[3]{};
        for (u32 i = 0; i < 3; i++) {
            writes[i].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
            writes[i].dstSet = frameSet;
            writes[i].dstBinding = i;
            writes[i].descriptorCount = 1;
        }
        writes[0].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        writes[0].pBufferInfo = &environment;
        writes[1].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        writes[1].pBufferInfo = &draws;
        writes[2].descriptorType = VK_DESCRIPTOR_TYPE_STORAGE_BUFFER;
        writes[2].pBufferInfo = &terrainSections;
        vkUpdateDescriptorSets(device, 3, writes, 0, nullptr);
    }

    static VkAccessFlags access(VkImageLayout layout) {
        switch (layout) {
            case VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL: return VK_ACCESS_TRANSFER_WRITE_BIT;
            case VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL: return VK_ACCESS_TRANSFER_READ_BIT;
            case VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL: return VK_ACCESS_SHADER_READ_BIT;
            case VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL:
                return VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT;
            case VK_IMAGE_LAYOUT_GENERAL:
                return VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT | VK_ACCESS_SHADER_READ_BIT;
            case VK_IMAGE_LAYOUT_PRESENT_SRC_KHR: return VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT;
            default: return 0;
        }
    }

    static VkPipelineStageFlags pipelineStage(VkImageLayout layout) {
        switch (layout) {
            case VK_IMAGE_LAYOUT_UNDEFINED: return VK_PIPELINE_STAGE_TOP_OF_PIPE_BIT;
            case VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL:
            case VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL: return VK_PIPELINE_STAGE_TRANSFER_BIT;
            case VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL: return VK_PIPELINE_STAGE_VERTEX_SHADER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
            case VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL:
                return VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT | VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;
            case VK_IMAGE_LAYOUT_GENERAL:
                return VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT;
            case VK_IMAGE_LAYOUT_PRESENT_SRC_KHR: return VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT;
            default: return VK_PIPELINE_STAGE_ALL_COMMANDS_BIT;
        }
    }

    void Renderer::imageBarrier(VkCommandBuffer commands, VkImage image, VkImageAspectFlags aspect, u32 levels,
                                VkImageLayout oldLayout,
                                VkImageLayout newLayout) {
        VkImageMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        barrier.srcAccessMask = access(oldLayout);
        barrier.dstAccessMask = access(newLayout);
        barrier.oldLayout = oldLayout;
        barrier.newLayout = newLayout;
        barrier.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.image = image;
        barrier.subresourceRange = {
            .aspectMask = aspect, .baseMipLevel = 0, .levelCount = levels, .baseArrayLayer = 0, .layerCount = VK_REMAINING_ARRAY_LAYERS
        };
        vkCmdPipelineBarrier(commands, pipelineStage(oldLayout), pipelineStage(newLayout), 0, 0, nullptr, 0, nullptr, 1,
                             &barrier);
    }

    static i32 colorMaterialMode(i32 mode) {
        switch (mode) {
            case gl::AMBIENT: return 1;
            case gl::DIFFUSE: return 2;
            case gl::EMISSION: return 3;
            case gl::SPECULAR: return 4;
            default: return 0;
        }
    }

    void Renderer::writeEnvironment(EnvironmentBlock *block, bool flipY) {
        float matrix[16];
        std::memcpy(matrix, state.projection.top(), 64);
        for (int column = 0; column < 4; column++) {
            float *c = matrix + column * 4;
            if (flipY) c[1] = -c[1];
            c[2] = 0.5f * (c[2] + c[3]);
        }
        std::memcpy(block->projection, matrix, 64);
        std::memcpy(block->textureMatrix0, state.texture(0).top(), 64);
        std::memcpy(block->textureMatrix1, state.texture(1).top(), 64);
        for (int light = 0; light < 2; light++) {
            std::memcpy(block->lightPosition[light], state.lightPositions + light * 4, 16);
            std::memcpy(block->lightDiffuse[light], state.lightDiffuse + light * 4, 16);
        }
        float ambient[4];
        std::memcpy(ambient, state.lightModelAmbientValue, 16);
        for (int light = 0; light < 8; light++) {
            if (!state.lights[light]) continue;
            for (int i = 0; i < 3; i++) ambient[i] += state.lightAmbient[light * 4 + i];
        }
        std::memcpy(block->sceneAmbient, ambient, 16);
        constexpr float materialAmbient[4] = {0.2f, 0.2f, 0.2f, 1.0f};
        constexpr float materialDiffuse[4] = {0.8f, 0.8f, 0.8f, 1.0f};
        constexpr float materialEmission[4] = {0.0f, 0.0f, 0.0f, 1.0f};
        std::memcpy(block->materialAmbient, materialAmbient, 16);
        std::memcpy(block->materialDiffuse, materialDiffuse, 16);
        std::memcpy(block->materialEmission, materialEmission, 16);
        std::memcpy(block->fogColor, state.fogColorValue, 16);
        float range = state.fogEndValue - state.fogStartValue;
        block->fogParams[0] = state.fogStartValue;
        block->fogParams[1] = state.fogEndValue;
        block->fogParams[2] = state.fogDensityValue;
        block->fogParams[3] = range != 0.0f ? 1.0f / range : 0.0f;
        std::memcpy(block->overlayColor, state.overlayColor, 16);
        i32 modes = 0;
        for (int coordinate = 0; coordinate < 4; coordinate++) {
            bool eye = state.texGenModes[coordinate] == gl::EYE_LINEAR;
            std::memcpy(block->texGenPlanes[coordinate], (eye ? state.eyePlanes : state.objectPlanes) + coordinate * 4,
                        16);
            if (eye) modes |= 1 << (coordinate * 2);
        }
        i32 flags = 0;
        if (state.lighting) flags |= ff::LIGHTING;
        for (int light = 0; light < 2; light++) if (state.lights[light]) flags |= ff::LIGHT0 << light;
        if (state.colorMaterialEnabled) flags |= ff::COLOR_MATERIAL;
        flags |= colorMaterialMode(state.colorMaterialMode) << ff::COLOR_MATERIAL_SHIFT;
        if (state.fogEnabled && !(externalPass && irisFogDisabled)) flags |= ff::FOG;
        if (state.fogRadialValue) flags |= ff::FOG_RADIAL;
        if (state.alphaTest) flags |= ff::ALPHA_TEST;
        if (state.overlayEnabled) flags |= ff::OVERLAY;
        if (state.normalizeEnabled) flags |= ff::NORMALIZE;
        for (int coordinate = 0; coordinate < 4; coordinate++)
            if (state.texGenEnabled[coordinate])
                flags |= ff::TEXGEN_S << coordinate;
        i32 fogMode = state.fogModeValue == gl::LINEAR ? 0 : (state.fogModeValue == gl::EXP ? 1 : 2);
        block->flags[0] = flags;
        block->flags[1] = state.alphaFunctionValue - gl::NEVER;
        block->flags[2] = fogMode;
        block->flags[3] = modes;
        block->alphaReference[0] = state.alphaReference;

        block->alphaReference[1] = state.programValues[0];
        block->alphaReference[2] = state.programValues[1];
        block->alphaReference[3] = state.programValues[2];
    }


    // the words before a program's uniforms: 0-3 the projection as OpenGL has it, then 4 (flip y, target height, 0, 0)
    static constexpr u32 PROGRAM_HEADER_WORDS = 20;

    u32 Renderer::programBlocks() const {
        if (state.customProgramValue == 0) return 0;
        u64 bytes = (PROGRAM_HEADER_WORDS + state.programWords.size()) * 4;
        return static_cast<u32>((bytes + sizeof(EnvironmentBlock) - 1) / sizeof(EnvironmentBlock));
    }

    void Renderer::writeProgramData(EnvironmentBlock *block, bool flipY) {
        if (state.customProgramValue == 0) return;
        auto *words = reinterpret_cast<u32 *>(block + 1);
        std::memcpy(words, state.projection.top(), 64);
        float header[4] = {flipY ? 1.0f : 0.0f, static_cast<float>(target->height()), 0.0f, 0.0f};
        std::memcpy(words + 16, header, 16);
        if (!state.programWords.empty()) {
            std::memcpy(words + PROGRAM_HEADER_WORDS, state.programWords.data(), state.programWords.size() * 4);
        }
    }

    void Renderer::writeRecord(DrawRecord *drawRecord, u32 flags, i32 texture0, i32 texture1) {
        const float *modelView = state.modelView.top();
        std::memcpy(drawRecord->modelView, modelView, 64);
        if (state.lighting || externalPass) {
            mat4::normalMatrix(modelView, state.rescaleNormal, &drawRecord->normalMatrix[0][0]);
        }
        std::memcpy(drawRecord->color, state.colorValue, 16);
        drawRecord->normal[0] = state.normalValue[0];
        drawRecord->normal[1] = state.normalValue[1];
        drawRecord->normal[2] = state.normalValue[2];
        drawRecord->normal[3] = 0.0f;
        std::memcpy(drawRecord->texCoord0, state.texCoords, 16);
        std::memcpy(drawRecord->texCoord1, state.texCoords + 4, 16);
        if (externalPass && !(state.textureEnabled(1) && state.boundTexture(1))) {
            drawRecord->texCoord1[0] = 240.0f;
            drawRecord->texCoord1[1] = 240.0f;
            drawRecord->texCoord1[2] = 0.0f;
            drawRecord->texCoord1[3] = 1.0f;
        }
        drawRecord->textures[0] = texture0;
        drawRecord->textures[1] = texture1;
        drawRecord->textures[2] = static_cast<i32>(flags);
        drawRecord->textures[3] = currentEnvironment;
        drawRecord->ids[0] = state.drawIdValues[0];
        drawRecord->ids[1] = state.drawIdValues[1];
        drawRecord->ids[2] = state.drawIdValues[2];
        drawRecord->ids[3] = recordStage;
        drawRecord->pbr[0] = 0;
        drawRecord->pbr[1] = 0;
        drawRecord->pbr[2] = 0;
        drawRecord->pbr[3] = 0;
        if (state.customProgramValue != 0 && !externalPass && contextValue->textures->bindless()) {

            for (int unit = 2; unit < 6; unit++) drawRecord->pbr[unit - 2] = static_cast<i32>(textureHandles[unit]);
        }
        drawRecord->blend[0] = recordBlend[0];
        drawRecord->blend[1] = recordBlend[1];
        drawRecord->blend[2] = recordBlend[2];
        drawRecord->blend[3] = recordBlend[3];
        if (externalPass && contextValue->textures->bindless()) {
            Texture *albedo = state.textureEnabled(0) ? state.boundTexture(0) : nullptr;
            drawRecord->pbr[0] = companionHandle(albedo ? albedo->normals : nullptr, defaultNormals);
            drawRecord->pbr[1] = companionHandle(albedo ? albedo->specular : nullptr, defaultSpecular);
            drawRecord->pbr[2] = albedo ? static_cast<i32>(albedo->width()) : 0;
            drawRecord->pbr[3] = albedo ? static_cast<i32>(albedo->height()) : 0;
        }
    }

    i32 Renderer::companionHandle(Texture *companion, Texture *fallbackCompanion) {
        Texture *chosen = companion && companion->complete() ? companion : fallbackCompanion;
        if (!chosen || !chosen->complete()) chosen = fallback.get();
        chosen->usedSerial = serial;
        return static_cast<i32>(chosen->handle());
    }
} // namespace at
