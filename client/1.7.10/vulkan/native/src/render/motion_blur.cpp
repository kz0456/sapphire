#include "render/motion_blur.h"

#include "core/error.h"
#include "core/log.h"
#include "render/pipelines.h"
#include "render/renderer.h"
#include "render/targets.h"
#include "vulkan/descriptors.h"
#include "vulkan/device.h"
#include "vulkan/memory.h"
#include "vulkan/render_pass.h"

#include <cstring>
#include <iterator>

namespace at {
    static constexpr u32 SETS = 16;
    static constexpr VkPipelineStageFlags DEPTH_STAGES = VK_PIPELINE_STAGE_EARLY_FRAGMENT_TESTS_BIT |
                                                         VK_PIPELINE_STAGE_LATE_FRAGMENT_TESTS_BIT;

    static VkImageMemoryBarrier barrier(VkImage image, VkImageAspectFlags aspect, VkAccessFlags from, VkImageLayout oldLayout,
                                        VkAccessFlags to, VkImageLayout newLayout) {
        VkImageMemoryBarrier barrier{.sType = VK_STRUCTURE_TYPE_IMAGE_MEMORY_BARRIER};
        barrier.srcAccessMask = from;
        barrier.dstAccessMask = to;
        barrier.oldLayout = oldLayout;
        barrier.newLayout = newLayout;
        barrier.srcQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.dstQueueFamilyIndex = VK_QUEUE_FAMILY_IGNORED;
        barrier.image = image;
        barrier.subresourceRange = {.aspectMask = aspect, .baseMipLevel = 0, .levelCount = 1, .baseArrayLayer = 0, .layerCount = 1};
        return barrier;
    }

    MotionBlur::MotionBlur(Renderer &renderer) : renderer(renderer) {
    }

    Context &MotionBlur::context() const {
        return renderer.context();
    }

    // only destroyed with the renderer, when the GPU has finished every frame
    MotionBlur::~MotionBlur() {
        VkDevice device = context().device->handle;
        if (depthView) vkDestroyImageView(device, depthView, nullptr);
        for (VkPipeline pipeline: pipelines) {
            if (pipeline) vkDestroyPipeline(device, pipeline, nullptr);
        }
        if (pool) vkDestroyDescriptorPool(device, pool, nullptr);
        if (layout) vkDestroyPipelineLayout(device, layout, nullptr);
        if (setLayout) vkDestroyDescriptorSetLayout(device, setLayout, nullptr);
    }

    bool MotionBlur::beginWorld(DrawTarget *target) {
        cancel();
        if (failed || !target->hasDepth()) return false;
        // compile now rather than in the first frame that moves
        prepare();
        pipeline(target->pass);
        recording = !unsupported;
        started = false;
        owner = target;
        return recording;
    }

    void MotionBlur::endWorld() {
        recording = false;
        readable = started;
    }

    void MotionBlur::release() {
        cancel();
        failed = false;
        releaseSet();
        releaseDepth();
        if (scene) renderer.defer([image = std::shared_ptr<GpuImage>(std::move(scene))] {
        });
    }

    void MotionBlur::releaseSet() {
        if (set) {
            renderer.defer([device = context().device->handle, pool = pool, set = set] {
                vkFreeDescriptorSets(device, pool, 1, &set);
            });
        }
        set = VK_NULL_HANDLE;
        setScene = setDepth = VK_NULL_HANDLE;
    }

    void MotionBlur::releaseDepth() {
        if (!depth) return;
        renderer.defer([device = context().device->handle, view = depthView, image = std::shared_ptr<GpuImage>(std::move(depth))] {
            vkDestroyImageView(device, view, nullptr);
        });
        depthView = VK_NULL_HANDLE;
    }

    void MotionBlur::prepare() {
        if (layout) return;
        Device &device = *context().device;
        VkFormatProperties properties;
        vkGetPhysicalDeviceFormatProperties(device.physical, device.depthFormat, &properties);
        if (!(properties.optimalTilingFeatures & VK_FORMAT_FEATURE_SAMPLED_IMAGE_BIT)) {
            log::warn("The depth buffer cannot be read, motion blur follows turning only");
            unsupported = true;
        }
        SamplerState state{};
        state.magFilter = state.minFilter = VK_FILTER_LINEAR;
        state.mipmapMode = VK_SAMPLER_MIPMAP_MODE_NEAREST;
        state.addressU = state.addressV = VK_SAMPLER_ADDRESS_MODE_CLAMP_TO_EDGE;
        state.anisotropy = 1.0f;
        sampler = context().samplers->get(state);

        VkDescriptorSetLayoutBinding bindings[2]{};
        for (u32 i = 0; i < 2; i++) {
            bindings[i].binding = i;
            bindings[i].descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
            bindings[i].descriptorCount = 1;
            bindings[i].stageFlags = VK_SHADER_STAGE_FRAGMENT_BIT;
        }
        VkDescriptorSetLayoutCreateInfo setInfo{.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_LAYOUT_CREATE_INFO};
        setInfo.bindingCount = 2;
        setInfo.pBindings = bindings;
        check(vkCreateDescriptorSetLayout(device.handle, &setInfo, nullptr, &setLayout), "vkCreateDescriptorSetLayout");
        VkDescriptorPoolSize size{VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, SETS * 2};
        VkDescriptorPoolCreateInfo poolInfo{.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_POOL_CREATE_INFO};
        poolInfo.flags = VK_DESCRIPTOR_POOL_CREATE_FREE_DESCRIPTOR_SET_BIT;
        poolInfo.maxSets = SETS;
        poolInfo.poolSizeCount = 1;
        poolInfo.pPoolSizes = &size;
        check(vkCreateDescriptorPool(device.handle, &poolInfo, nullptr, &pool), "vkCreateDescriptorPool");
        VkPushConstantRange range{VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(Constants)};
        VkPipelineLayoutCreateInfo layoutInfo{.sType = VK_STRUCTURE_TYPE_PIPELINE_LAYOUT_CREATE_INFO};
        layoutInfo.setLayoutCount = 1;
        layoutInfo.pSetLayouts = &setLayout;
        layoutInfo.pushConstantRangeCount = 1;
        layoutInfo.pPushConstantRanges = &range;
        check(vkCreatePipelineLayout(device.handle, &layoutInfo, nullptr, &layout), "vkCreatePipelineLayout");
    }

    VkPipeline MotionBlur::pipeline(RenderPassType &pass) {
        if (pass.id >= std::size(pipelines)) return VK_NULL_HANDLE;
        VkPipeline &pipeline = pipelines[pass.id];
        if (pipeline) return pipeline;
        VkPipelineShaderStageCreateInfo stages[2]{};
        for (u32 i = 0; i < 2; i++) {
            stages[i].sType = VK_STRUCTURE_TYPE_PIPELINE_SHADER_STAGE_CREATE_INFO;
            stages[i].stage = i ? VK_SHADER_STAGE_FRAGMENT_BIT : VK_SHADER_STAGE_VERTEX_BIT;
            stages[i].module = context().shaders->motionBlur(i != 0);
            stages[i].pName = "main";
        }
        VkPipelineVertexInputStateCreateInfo vertices{.sType = VK_STRUCTURE_TYPE_PIPELINE_VERTEX_INPUT_STATE_CREATE_INFO};
        VkPipelineInputAssemblyStateCreateInfo assembly{.sType = VK_STRUCTURE_TYPE_PIPELINE_INPUT_ASSEMBLY_STATE_CREATE_INFO};
        assembly.topology = VK_PRIMITIVE_TOPOLOGY_TRIANGLE_LIST;
        VkPipelineViewportStateCreateInfo viewport{.sType = VK_STRUCTURE_TYPE_PIPELINE_VIEWPORT_STATE_CREATE_INFO};
        viewport.viewportCount = 1;
        viewport.scissorCount = 1;
        VkPipelineRasterizationStateCreateInfo raster{.sType = VK_STRUCTURE_TYPE_PIPELINE_RASTERIZATION_STATE_CREATE_INFO};
        raster.polygonMode = VK_POLYGON_MODE_FILL;
        raster.cullMode = VK_CULL_MODE_NONE;
        raster.lineWidth = 1.0f;
        VkPipelineMultisampleStateCreateInfo samples{.sType = VK_STRUCTURE_TYPE_PIPELINE_MULTISAMPLE_STATE_CREATE_INFO};
        samples.rasterizationSamples = VK_SAMPLE_COUNT_1_BIT;
        VkPipelineDepthStencilStateCreateInfo depthState{.sType = VK_STRUCTURE_TYPE_PIPELINE_DEPTH_STENCIL_STATE_CREATE_INFO};
        VkPipelineColorBlendAttachmentState attachment{};
        attachment.colorWriteMask = VK_COLOR_COMPONENT_R_BIT | VK_COLOR_COMPONENT_G_BIT | VK_COLOR_COMPONENT_B_BIT |
                                    VK_COLOR_COMPONENT_A_BIT;
        VkPipelineColorBlendStateCreateInfo blend{.sType = VK_STRUCTURE_TYPE_PIPELINE_COLOR_BLEND_STATE_CREATE_INFO};
        blend.attachmentCount = 1;
        blend.pAttachments = &attachment;
        constexpr VkDynamicState dynamics[] = {VK_DYNAMIC_STATE_VIEWPORT, VK_DYNAMIC_STATE_SCISSOR};
        VkPipelineDynamicStateCreateInfo dynamic{.sType = VK_STRUCTURE_TYPE_PIPELINE_DYNAMIC_STATE_CREATE_INFO};
        dynamic.dynamicStateCount = 2;
        dynamic.pDynamicStates = dynamics;
        VkGraphicsPipelineCreateInfo info{.sType = VK_STRUCTURE_TYPE_GRAPHICS_PIPELINE_CREATE_INFO};
        info.stageCount = 2;
        info.pStages = stages;
        info.pVertexInputState = &vertices;
        info.pInputAssemblyState = &assembly;
        info.pViewportState = &viewport;
        info.pRasterizationState = &raster;
        info.pMultisampleState = &samples;
        info.pDepthStencilState = &depthState;
        info.pColorBlendState = &blend;
        info.pDynamicState = &dynamic;
        info.layout = layout;
        info.renderPass = pass.compatible();
        check(vkCreateGraphicsPipelines(context().device->handle, context().pipelines->cacheHandle(), 1, &info, nullptr,
                                        &pipeline), "vkCreateGraphicsPipelines");
        return pipeline;
    }

    bool MotionBlur::ensureDepth(DrawTarget &target) {
        if (depth && depth->width == target.width() && depth->height == target.height()) return true;
        if (failed) return false;
        releaseSet();
        releaseDepth();
        Device &device = *context().device;
        try {
            depth = std::make_unique<GpuImage>(device, *context().allocator, target.width(), target.height(), 1, device.depthFormat,
                                               device.depthAspect,
                                               VK_IMAGE_USAGE_DEPTH_STENCIL_ATTACHMENT_BIT | VK_IMAGE_USAGE_SAMPLED_BIT);
        } catch (const Error &error) {
            log::warn("No memory for the motion blur's depth buffer: %s", error.what());
            failed = true;
            return false;
        }
        // a picture with stencil can only be sampled one aspect at a time
        VkImageViewCreateInfo info{.sType = VK_STRUCTURE_TYPE_IMAGE_VIEW_CREATE_INFO};
        info.image = depth->handle;
        info.viewType = VK_IMAGE_VIEW_TYPE_2D;
        info.format = depth->format;
        info.subresourceRange = {.aspectMask = VK_IMAGE_ASPECT_DEPTH_BIT, .baseMipLevel = 0, .levelCount = 1, .baseArrayLayer = 0, .layerCount = 1};
        check(vkCreateImageView(device.handle, &info, nullptr, &depthView), "vkCreateImageView");
        depthSerial++;
        return true;
    }

    VkFramebuffer MotionBlur::framebuffer(DrawTarget &target, bool &first) {
        first = !started;
        // the window was resized in the middle of the world, so what is there no longer fits it
        bool resized = started && (depth->width != target.width() || depth->height != target.height());
        if (resized || !ensureDepth(target)) {
            cancel();
            return VK_NULL_HANDLE;
        }
        if (first) {
            VkImageMemoryBarrier begin = barrier(depth->handle, depth->aspect, VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT,
                                                 VK_IMAGE_LAYOUT_UNDEFINED,
                                                 VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_READ_BIT | VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT,
                                                 VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL);
            vkCmdPipelineBarrier(renderer.commands(), DEPTH_STAGES | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, DEPTH_STAGES, 0, 0, nullptr, 0,
                                 nullptr, 1, &begin);
            started = true;
        }
        return target.framebuffer(depth->view, depthSerial);
    }

    bool MotionBlur::ensureScene(VkFormat format, u32 width, u32 height) {
        if (scene && scene->width == width && scene->height == height && scene->format == format) return true;
        releaseSet();
        if (scene) renderer.defer([image = std::shared_ptr<GpuImage>(std::move(scene))] {
        });
        try {
            scene = std::make_unique<GpuImage>(*context().device, *context().allocator, width, height, 1, format,
                                               VK_IMAGE_ASPECT_COLOR_BIT, VK_IMAGE_USAGE_SAMPLED_BIT | VK_IMAGE_USAGE_TRANSFER_DST_BIT);
        } catch (const Error &) {
            return false;
        }
        return true;
    }

    bool MotionBlur::ensureSet(bool withDepth) {
        VkImageView depthImage = withDepth ? depthView : scene->view;
        if (set && setScene == scene->view && setDepth == depthImage) return true;
        releaseSet();
        VkDevice device = context().device->handle;
        VkDescriptorSetAllocateInfo allocate{.sType = VK_STRUCTURE_TYPE_DESCRIPTOR_SET_ALLOCATE_INFO};
        allocate.descriptorPool = pool;
        allocate.descriptorSetCount = 1;
        allocate.pSetLayouts = &setLayout;
        // when full, older sets still wait for their frames, and this frame goes without blur
        if (vkAllocateDescriptorSets(device, &allocate, &set) != VK_SUCCESS) {
            set = VK_NULL_HANDLE;
            return false;
        }
        setScene = scene->view;
        setDepth = depthImage;
        VkDescriptorImageInfo images[2] = {
            {sampler, setScene, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL},
            {sampler, setDepth, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL}
        };
        VkWriteDescriptorSet writes[2]{};
        for (u32 i = 0; i < 2; i++) {
            writes[i].sType = VK_STRUCTURE_TYPE_WRITE_DESCRIPTOR_SET;
            writes[i].dstSet = set;
            writes[i].dstBinding = i;
            writes[i].descriptorCount = 1;
            writes[i].descriptorType = VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
            writes[i].pImageInfo = &images[i];
        }
        vkUpdateDescriptorSets(device, 2, writes, 0, nullptr);
        return true;
    }

    void MotionBlur::apply(const Motion &motion) {
        DrawTarget &target = renderer.currentTarget();
        if (!target.colorReadable()) return;
        prepare();
        VkPipeline blur = pipeline(target.pass);
        const u32 width = target.width(), height = target.height();
        if (!blur || !ensureScene(target.pass.colorFormat, width, height)) return;
        bool withDepth = readable && owner == &target && motion.useDepth > 0.0f && depth->width == width && depth->height == height;
        if (!ensureSet(withDepth)) return;

        VkCommandBuffer commands = renderer.commands();
        VkImage image = target.colorImage();
        VkImageMemoryBarrier before[3] = {
            barrier(image, VK_IMAGE_ASPECT_COLOR_BIT, VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, target.colorLayout(),
                    VK_ACCESS_TRANSFER_READ_BIT, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL),
            barrier(scene->handle, VK_IMAGE_ASPECT_COLOR_BIT, 0, VK_IMAGE_LAYOUT_UNDEFINED,
                    VK_ACCESS_TRANSFER_WRITE_BIT, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL),
        };
        if (withDepth) {
            before[2] = barrier(depth->handle, depth->aspect, VK_ACCESS_DEPTH_STENCIL_ATTACHMENT_WRITE_BIT,
                                VK_IMAGE_LAYOUT_DEPTH_STENCIL_ATTACHMENT_OPTIMAL, VK_ACCESS_SHADER_READ_BIT,
                                VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL);
            // one blur per world, as its layout has changed now
            readable = false;
        }
        vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT | DEPTH_STAGES,
                             VK_PIPELINE_STAGE_TRANSFER_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, 0, 0, nullptr, 0, nullptr,
                             withDepth ? 3 : 2, before);
        VkImageCopy region{};
        region.srcSubresource = {.aspectMask = VK_IMAGE_ASPECT_COLOR_BIT, .mipLevel = 0, .baseArrayLayer = 0, .layerCount = 1};
        region.dstSubresource = region.srcSubresource;
        region.extent = {.width = width, .height = height, .depth = 1};
        vkCmdCopyImage(commands, image, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL, scene->handle, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL, 1,
                       &region);
        VkImageMemoryBarrier after[2] = {
            barrier(image, VK_IMAGE_ASPECT_COLOR_BIT, 0, VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL,
                    VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT, target.colorLayout()),
            barrier(scene->handle, VK_IMAGE_ASPECT_COLOR_BIT, VK_ACCESS_TRANSFER_WRITE_BIT, VK_IMAGE_LAYOUT_TRANSFER_DST_OPTIMAL,
                    VK_ACCESS_SHADER_READ_BIT, VK_IMAGE_LAYOUT_SHADER_READ_ONLY_OPTIMAL)
        };
        vkCmdPipelineBarrier(commands, VK_PIPELINE_STAGE_TRANSFER_BIT,
                             VK_PIPELINE_STAGE_COLOR_ATTACHMENT_OUTPUT_BIT | VK_PIPELINE_STAGE_FRAGMENT_SHADER_BIT, 0, 0, nullptr, 0,
                             nullptr, 2, after);

        if (!renderer.beginFullPass()) return;
        Constants constants{};
        std::memcpy(constants.turnX, motion.turnX, sizeof(motion.turnX));
        std::memcpy(constants.turnY, motion.turnY, sizeof(motion.turnY));
        std::memcpy(constants.turnW, motion.turnW, sizeof(motion.turnW));
        std::memcpy(constants.travel, motion.travel, sizeof(motion.travel));
        if (target.pass.flipY()) {
            // the window's first row is at the top
            constants.turnX[1] = -constants.turnX[1];
            constants.turnW[1] = -constants.turnW[1];
            constants.turnY[0] = -constants.turnY[0];
            constants.turnY[2] = -constants.turnY[2];
            constants.turnY[3] = -constants.turnY[3];
            constants.travel[1] = -constants.travel[1];
        }
        constants.travel[3] = motion.longest;
        constants.depthSize[0] = motion.depthScale;
        constants.depthSize[1] = motion.depthOffset;
        constants.depthSize[2] = static_cast<float>(width);
        constants.depthSize[3] = static_cast<float>(height);
        constants.look[0] = motion.samples;
        constants.look[1] = motion.noise;
        constants.look[2] = withDepth ? 1.0f : 0.0f;
        VkViewport viewport{0.0f, 0.0f, static_cast<float>(width), static_cast<float>(height), 0.0f, 1.0f};
        vkCmdSetViewport(commands, 0, 1, &viewport);
        vkCmdBindPipeline(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, blur);
        vkCmdBindDescriptorSets(commands, VK_PIPELINE_BIND_POINT_GRAPHICS, layout, 0, 1, &set, 0, nullptr);
        vkCmdPushConstants(commands, layout, VK_SHADER_STAGE_FRAGMENT_BIT, 0, sizeof(constants), &constants);
        vkCmdDraw(commands, 3, 1, 0, 0);
    }
} // namespace at
