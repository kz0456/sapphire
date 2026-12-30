#pragma once

#include "core/common.h"
#include "core/vk.h"
#include "memory/u64_map.h"

#include <atomic>
#include <condition_variable>
#include <deque>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <unordered_map>
#include <unordered_set>
#include <vector>

namespace at {
    class Device;
    class RenderPassType;
    class VertexLayouts;
    struct VertexLayout;

    class CustomPrograms;

    class ShaderLibrary {
    public:
        explicit ShaderLibrary(const Device &device);

        ~ShaderLibrary();


        CustomPrograms &custom() { return *customPrograms; }

        VkShaderModule vertex(u32 mask, bool flat);

        VkShaderModule fragment(bool flat, bool bindless, bool noDiscard = false);

        VkShaderModule program(u32 kind, bool bindless);

        VkShaderModule motionBlur(bool fragment);

        VkShaderModule terrainVertex();

        VkShaderModule terrainFastVertex();

        VkShaderModule terrainFastFragment(bool noDiscard);

        void preload(bool bindless);

    private:
        VkShaderModule module(const std::string &module_name);

        const Device &device;
        std::unordered_map<std::string, VkShaderModule> modules;
        std::unique_ptr<CustomPrograms> customPrograms;
    };

    // what terrain_fast.frag needs to know about a layer, the same for all of it
    struct TerrainLayer {
        float fogColor[3];
        float alphaReference;
        i32 atlas;
        i32 alphaFunction;
        i32 paint;
    };

    // Color Grading without its gamma: three weights and an offset for red, green and blue (see grade.glsl)
    struct Grade {
        float colors[12] = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};
        float gamma = 1.0f;
    };

    constexpr u32 GRADE_OFFSET = 32;

    class Pipelines {
    public:
        Pipelines(const Device &device, ShaderLibrary &shaders, std::string cacheFile);

        ~Pipelines();

        AT_INLINE VkPipeline get(u64 key, const VertexLayout &vertexLayout, RenderPassType &pass) {
            u64 found = pipelines.get(key);
            if (AT_LIKELY(found != 0)) return reinterpret_cast<VkPipeline>(found);
            return create(key, vertexLayout, pass);
        }

        void prewarm(VertexLayouts &layouts, RenderPassType *const (&passes)[5]);

        void save() const;

        void stop();

        [[nodiscard]] VkPipelineCache cacheHandle() const { return cache; }

        VkDescriptorSetLayout frameSetLayout = VK_NULL_HANDLE;
        VkDescriptorSetLayout textureSetLayout = VK_NULL_HANDLE;
        VkPipelineLayout layout = VK_NULL_HANDLE;

    private:
        struct Recipe {
            u64 key = 0;
            const VertexLayout *layout = nullptr;
            RenderPassType *pass = nullptr;
        };

        AT_NOINLINE VkPipeline create(u64 key, const VertexLayout &vertexLayout, RenderPassType &pass);

        VkPipeline compile(u64 key, const VertexLayout &vertexLayout, RenderPassType &pass) const;

        std::vector<Recipe> parse(const char *bytes, std::size_t length, VertexLayouts &layouts,
                                  RenderPassType *const (&passes)[5]);

        // both with the lock held
        void remember(u64 key, const VertexLayout &vertexLayout);

        [[nodiscard]] std::vector<char> serialize() const;

        void integrate();

        void work();

        const Device &device;
        ShaderLibrary &shaders;
        std::string cacheFile;
        VkPipelineCache cache = VK_NULL_HANDLE;
        U64Map pipelines{256};

        mutable std::mutex lock;
        std::condition_variable compiled;
        std::condition_variable queued;
        std::deque<Recipe> queue;
        std::unordered_set<u64> pending;
        std::vector<std::pair<u64, VkPipeline> > ready;
        std::atomic<bool> hasReady{false};
        std::vector<std::pair<u64, const VertexLayout *> > known;
        std::unordered_set<u64> knownSet;
        // the cost of first use seen by the render thread: pipelines compiled on the spot because no recorded key had
        // them,
        // and waits for a prewarm compile that had not finished yet
        std::size_t recorded = 0;
        std::size_t loadedCacheBytes = 0;
        u32 firstUseCompiles = 0;
        u32 prewarmWaits = 0;
        u64 firstUseNanos = 0;
        u64 prewarmWaitNanos = 0;
        bool stopping = false;
        bool keysChanged = false;
        bool keysWriting = false;
        std::vector<std::thread> workers;
    };
} // namespace at
