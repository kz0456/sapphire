#pragma once

#include "core/common.h"
#include "core/vk.h"
#include "vulkan/presenter.h"

#include <memory>
#include <vector>

namespace at {
    class Device;
    class GpuImage;
    class MemoryAllocator;






    class OffscreenPresenter final : public Presenter {
    public:
        OffscreenPresenter(const Device &device, MemoryAllocator &allocator);

        ~OffscreenPresenter() override;

        bool create(u32 requestedWidth, u32 requestedHeight, bool vsync) override;

        int acquire(VkSemaphore available) override;

        void sync(SubmitSync &sync, VkCommandBuffer commands, u32 index, bool first, bool presenting) override;

        bool present(u32 index) override;

        bool setVsync(bool) override { return true; }

    private:
        const Device &device;
        MemoryAllocator &allocator;
        std::vector<std::unique_ptr<GpuImage>> owned;
        u32 next = 0;
    };

    /**
     * Returns the system Vulkan loader's vkGetInstanceProcAddr for a headless game, which has no SDL window to ask, or
     * null when it is missing.
     */
    PFN_vkGetInstanceProcAddr loadVulkanLoader();
} // namespace at
