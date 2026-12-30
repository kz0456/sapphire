#pragma once

#include "core/common.h"
#include "core/vk.h"

#include <array>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace at {
    class Device;

    namespace shaderpack {
        class ShaderCompiler;
    }


    // compiles GLSL for Vulkan with glslang
    // the fragment stage is compiled once, and the vertex stage once per set of vertex attributes it is drawn with (the
    // HAS_* defines)
    // programs with the same sources share an id, so linking one again does not use up the ids
    class CustomPrograms {
    public:
        // the pipeline key has 5 bits for the id, where 0 is no program
        static constexpr u32 MAX = 31;

        explicit CustomPrograms(const Device &device);

        ~CustomPrograms();

        CustomPrograms(const CustomPrograms &) = delete;

        CustomPrograms &operator=(const CustomPrograms &) = delete;

        // returns the program's id, or 0 with the reason in log
        u32 create(const std::string &vertex, const std::string &fragment, std::string &log);

        // the vertex stage for a layout's shader mask (VertexLayout::COLOR and so on)
        VkShaderModule vertex(u32 id, u32 mask);

        VkShaderModule fragment(u32 id);

    private:
        struct Program {
            std::string vertex;
            std::string fragment;
            VkShaderModule fragmentModule = VK_NULL_HANDLE;
            std::array<VkShaderModule, 16> vertexModules{};
        };

        VkShaderModule build(bool vertexStage, const std::string &source, u32 mask, std::string &log);

        const Device &device;
        std::unique_ptr<shaderpack::ShaderCompiler> compiler;
        std::mutex lock;
        std::vector<Program> programs;
    };
} // namespace at
