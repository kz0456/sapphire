#pragma once

#include "core/common.h"
#include "core/vk.h"
#include "render/texture.h"
#include "vulkan/memory.h"
#include "vulkan/presenter.h"

#include <memory>
#include <vector>

namespace at {
    class Device;
    class RenderPassType;

    class DrawTarget {
    public:
        explicit DrawTarget(RenderPassType &pass) : pass(pass) {
        }

        virtual ~DrawTarget() = default;

        [[nodiscard]] virtual u32 width() const = 0;

        [[nodiscard]] virtual u32 height() const = 0;

        virtual VkFramebuffer framebuffer() = 0;

        // the same picture with another depth buffer of its size, where `serial` changes when that buffer does
        virtual VkFramebuffer framebuffer(VkImageView otherDepth, u64 serial) = 0;

        // the picture, once it has been drawn into and can be copied from
        [[nodiscard]] virtual bool colorReadable() const = 0;

        [[nodiscard]] virtual VkImage colorImage() const = 0;

        [[nodiscard]] virtual VkImageLayout colorLayout() const = 0;

        [[nodiscard]] virtual VkAttachmentLoadOp loadOp() const = 0;

        [[nodiscard]] virtual VkAttachmentLoadOp depthLoadOp() const { return loadOp(); }

        virtual void passStarted(bool ownDepth) {
        }

        virtual VkRenderPass renderPass(VkAttachmentLoadOp colorLoad, VkAttachmentLoadOp depthLoad);

        [[nodiscard]] virtual u32 depthAttachmentIndex() const { return 1; }

        [[nodiscard]] virtual bool ignoresColorClear() const { return false; }

        [[nodiscard]] virtual bool hasDepth() const;

        RenderPassType &pass;
    };

    class Framebuffer final : public DrawTarget {
    public:
        Framebuffer(const Device &device, MemoryAllocator &allocator, RenderPassType &pass, u32 width, u32 height);

        ~Framebuffer() override;

        [[nodiscard]] u32 width() const override { return widthValue; }
        [[nodiscard]] u32 height() const override { return heightValue; }
        VkFramebuffer framebuffer() override { return handle; }
        VkFramebuffer framebuffer(VkImageView otherDepth, u64 serial) override;
        [[nodiscard]] bool colorReadable() const override { return true; }
        [[nodiscard]] VkImage colorImage() const override { return color->handle; }
        [[nodiscard]] VkImageLayout colorLayout() const override { return VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL; }
        [[nodiscard]] VkAttachmentLoadOp loadOp() const override { return VK_ATTACHMENT_LOAD_OP_LOAD; }

        std::unique_ptr<GpuImage> color;
        std::unique_ptr<GpuImage> depth;
        Texture texture;

    private:
        const Device &device;
        u32 widthValue;
        u32 heightValue;
        VkFramebuffer handle = VK_NULL_HANDLE;
        VkFramebuffer otherHandle = VK_NULL_HANDLE;
        u64 otherSerial = 0;
    };

    using WindowSizeFunction = bool (*)(void *window, int *width, int *height);

    class SurfaceTarget final : public DrawTarget {
    public:
        SurfaceTarget(const Device &device, MemoryAllocator &allocator, void *window, WindowSizeFunction windowSize,
                      RenderPassType &pass,
                      Presenter &presenter);

        ~SurfaceTarget() override;

        [[nodiscard]] u32 width() const override;

        [[nodiscard]] u32 height() const override;

        VkFramebuffer framebuffer() override;

        VkFramebuffer framebuffer(VkImageView otherDepth, u64 serial) override;

        [[nodiscard]] bool colorReadable() const override {
            return imageIndex >= 0 && presenter.readSource && (startedThisFrame || written);
        }

        [[nodiscard]] VkImage colorImage() const override { return image(); }

        [[nodiscard]] VkImageLayout colorLayout() const override { return presenter.layout; }

        // a new frame starts cleared even if the game did not ask for it, so what an older frame left there is never
        // shown or tested against
        [[nodiscard]] VkAttachmentLoadOp loadOp() const override {
            return startedThisFrame || written ? VK_ATTACHMENT_LOAD_OP_LOAD : VK_ATTACHMENT_LOAD_OP_CLEAR;
        }

        [[nodiscard]] VkAttachmentLoadOp depthLoadOp() const override {
            return depthStarted ? VK_ATTACHMENT_LOAD_OP_LOAD : VK_ATTACHMENT_LOAD_OP_CLEAR;
        }

        bool acquireImage() { return imageIndex >= 0 || acquire(); }

        [[nodiscard]] bool blitTarget() const { return presenter.blitTarget; }
        [[nodiscard]] bool readSource() const { return presenter.readSource; }

        void markWritten() { written = true; }

        void passStarted(bool ownDepth) override {
            startedThisFrame = true;
            depthStarted |= ownDepth;
        }

        [[nodiscard]] VkImage image() const;

        u64 sampledImage();

        [[nodiscard]] VkImageLayout layout() const { return presenter.layout; }

        void sync(SubmitSync &sync, VkCommandBuffer commands, bool presenting);

        bool present();

        [[nodiscard]] VkExtent2D drawableExtent() const;

        void endFrame(VkExtent2D extent);

        void setVsync(bool enabled) {
            if (vsync != enabled && presenter.setVsync(enabled)) valid = false;
            vsync = enabled;
        }

        [[nodiscard]] bool vsyncEnabled() const { return vsync; }

        int imageIndex = -1;
        bool waited = false;
        VkSemaphore acquireSemaphore = VK_NULL_HANDLE;

    private:
        bool acquire();

        bool recreate();

        [[nodiscard]] VkFramebuffer createFramebuffer(VkImageView color, VkImageView depth) const;

        void destroyResources();

        const Device &device;
        MemoryAllocator &allocator;
        void *window;
        WindowSizeFunction windowSize;
        Presenter &presenter;
        VkExtent2D windowExtent;
        std::vector<VkFramebuffer> framebuffers;
        std::vector<VkFramebuffer> otherFramebuffers;
        u64 otherSerial = 0;
        std::vector<u64> sampledViews;
        std::unique_ptr<GpuImage> depth;
        bool valid = false;
        bool startedThisFrame = false;
        bool depthStarted = false;
        bool written = false;
        bool vsync = true;
        u32 frameCounter = 0;

    };
} // namespace at
