#pragma once

#include "core/common.h"
#include "core/vk.h"

#include <memory>

namespace at {
    class Device;
    class DrawTarget;
    class GpuImage;
    class Renderer;
    class RenderPassType;
    struct Context;

    /**
     * Blurs the picture by the motion of the camera.
     *
     * The world is drawn with a depth buffer of its own, as the game clears depth before it draws the hand and the
     * window's own depth is never stored. The blur reads that depth and a copy of the picture in one pass.
     */
    class MotionBlur {
    public:
        // the numbers of op::MOTION_BLUR, for a picture whose first row is at the bottom
        struct Motion {
            float turnX[4], turnY[4], turnW[4];
            float travel[3];
            float depthScale, depthOffset;
            float longest;
            float samples;
            float noise;
            float useDepth;
        };

        static constexpr u32 MOTION_SLOTS = sizeof(Motion) / sizeof(float);

        explicit MotionBlur(Renderer &renderer);

        ~MotionBlur();

        // begins the world, which is drawn into this target with the readable depth buffer
        // returns whether that depth buffer has to be cleared first
        bool beginWorld(DrawTarget *target);

        // ends the world, which returns the target's own depth buffer and makes this one readable
        void endWorld();

        // forgets the world of this frame, as the frame ended or it was drawn somewhere else
        void cancel() { recording = readable = false; }

        // must be called before this target is deleted
        void forget(const DrawTarget *target) {
            if (owner == target) cancel();
        }

        // frees the images
        void release();

        [[nodiscard]] bool drawing(const DrawTarget *target) const { return recording && owner == target; }

        // the framebuffer of a target together with the world's depth buffer, ready for a render pass
        VkFramebuffer framebuffer(DrawTarget &target, bool &first);

        // blurs the picture that has been drawn into the current target so far
        void apply(const Motion &motion);

    private:
        struct Constants {
            float turnX[4], turnY[4], turnW[4], travel[4], depthSize[4], look[4];
        };

        [[nodiscard]] Context &context() const;

        void prepare();

        VkPipeline pipeline(RenderPassType &pass);

        bool ensureDepth(DrawTarget &target);

        bool ensureScene(VkFormat format, u32 width, u32 height);

        bool ensureSet(bool withDepth);

        void releaseSet();

        void releaseDepth();

        Renderer &renderer;
        bool recording = false;
        bool readable = false;
        bool started = false;
        bool failed = false;
        bool unsupported = false;
        DrawTarget *owner = nullptr;

        std::unique_ptr<GpuImage> depth;
        VkImageView depthView = VK_NULL_HANDLE;
        u64 depthSerial = 0;
        std::unique_ptr<GpuImage> scene;

        VkSampler sampler = VK_NULL_HANDLE;
        VkDescriptorSetLayout setLayout = VK_NULL_HANDLE;
        VkPipelineLayout layout = VK_NULL_HANDLE;
        VkDescriptorPool pool = VK_NULL_HANDLE;
        VkDescriptorSet set = VK_NULL_HANDLE;
        VkImageView setScene = VK_NULL_HANDLE;
        VkImageView setDepth = VK_NULL_HANDLE;
        // by RenderPassType::id
        VkPipeline pipelines[5] = {};
    };
} // namespace at
