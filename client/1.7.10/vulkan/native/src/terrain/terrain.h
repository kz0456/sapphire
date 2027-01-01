#pragma once

#include "core/common.h"
#include "core/vk.h"
#include "kept_view.h"
#include "memory/range_allocator.h"
#include "render/commands.h"
#include "terrain/culling.h"
#include "terrain/mesher.h"
#include "terrain/occlusion.h"
#include "terrain/snapshot.h"
#include "terrain/tables.h"
#include "vulkan/staging_pool.h"
#include "vulkan/memory.h"

#include <atomic>
#include <condition_variable>
#include <deque>
#include <thread>
#include <unordered_map>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace at {
    class Renderer;

    namespace terrain {
        struct Snapshot;

        class VertexArena {
        public:
            static constexpr u64 BUFFER_VERTICES = 4ull << 20;

            explicit VertexArena(Renderer &renderer, u64 elementSize = sizeof(Vertex), u64 capacity = BUFFER_VERTICES,
                                 VkBufferUsageFlags usage = VK_BUFFER_USAGE_VERTEX_BUFFER_BIT)
                : renderer(renderer), elementSize(elementSize), capacity(capacity), usage(usage) {
            }

            ~VertexArena();

            bool allocate(u32 count, u32 &buffer, u32 &first);

            void release(u32 buffer, u32 first, u32 count) const;

            VkBuffer handle(u32 buffer) const;

            u32 bufferCount() const { return static_cast<u32>(buffers.size()); }

            u64 usedVertices() const;

        private:
            struct Block {
                std::unique_ptr<GpuBuffer> buffer;
                RangeAllocator ranges;

                explicit Block(u64 capacity) : ranges(capacity) {
                }
            };

            Renderer &renderer;
            u64 elementSize;
            u64 capacity;
            VkBufferUsageFlags usage;
            std::vector<std::unique_ptr<Block> > buffers;
        };

        struct SectionLayer {
            u32 buffer = 0;
            u32 first = 0;
            u32 vertices = 0;
            u32 bucketQuads[BUCKETS] = {};
            MeshBounds bounds;
            u32 indexBuffer = 0;
            u32 indexFirst = 0;
            u32 indexCount = 0;
            std::shared_ptr<const std::vector<float> > centroids;
            float sortedX = 0, sortedY = 0, sortedZ = 0;
            SortMode sortMode = SortMode::DISTANCE;
            std::vector<float> planes[3];
            u32 signature = 0;
            u32 sortToken = 0;
            bool sorting = false;
        };

        struct SectionState {
            i32 x = 0, y = 0, z = 0;
            bool valid = false;
            u32 version = 1;
            u32 builtVersion = 0;
            u32 buildingVersion = 0;
            bool building = false;
            bool dirty = true;
            bool important = false;
            bool compiled = false;
            Visibility visibility = 0;
            std::unique_ptr<OpaqueMask> opaque;
            u32 frame = 0;
            u64 dirtySequence = 0;
        };

        // most grid slots have no geometry
        // reset their coordinates and build state without constructing every layer's sort buffers again on a world
        // change
        struct Section : SectionState {
            SectionLayer layers[LAYERS];

            void resetState() { static_cast<SectionState &>(*this) = SectionState{}; }
        };

        struct SetupParameters {
            double x, y, z;
            double eyeHeight;
            i32 frame;
            i32 lookFace;
            bool smartCull;
            bool spectator;
            bool cameraInOpaque;
            bool frustumCull = true;
        };

        constexpr u32 MAX_LIGHTS = 16;

        // a light that moves, such as a held torch, in world coordinates
        // level is the block light at its center, which falls by one per block like that of a placed torch
        struct Light {
            double x, y, z, level;
        };

        class Terrain {
        public:
            explicit Terrain(Renderer &renderer);

            ~Terrain();

            void setTables(std::shared_ptr<const Tables> next);

            void configure(i32 distance);

            void clear();

            void markDirty(i32 minX, i32 minY, i32 minZ, i32 maxX, i32 maxY, i32 maxZ, bool important, u64 sequence);

            u64 nextDirtySequence() { return ++dirtyCounter; }

            [[nodiscard]] u64 dirtySequence() const { return dirtyCounter; }

            void invalidateClones(i32 minX, i32 minY, i32 minZ, i32 maxX, i32 maxY, i32 maxZ);

            void publish(u32 scheduleCap);

            u32 takeVisible();

            [[nodiscard]] const i32 *visibleData() const { return gameVisible.data(); }

            u32 takeSchedule(i32 *out, u32 max);

            std::string debugText();

            void setDrawn(u32 layer, u32 count) { drawnLayers[layer].store(count, std::memory_order_relaxed); }

            [[nodiscard]] u32 drawn(u32 layer) const { return drawnLayers[layer].load(std::memory_order_relaxed); }

            [[nodiscard]] bool extendedVertices() const { return arenaUnits == EXTENDED_UNITS; }

            void setup(const SetupParameters &parameters);

            void setLights(const u8 *data, u32 count);

            u32 schedule(i32 *out, u32 max);

            void abort(i32 x, i32 y, i32 z, u32 version);

            // sections of the last view that still wait for a build, are being built or wait for their upload
            [[nodiscard]] u32 pending() const;

            u32 upload(u64 budget, u64 budgetNanos);

            u32 draw(u32 layerIndex);

            void reserveDraw(u32 layerIndex);

            void beginShadowView(double x, double y, double z, const op::ShadowCulling &culling);

            void endShadowView();

            u32 sortTranslucent(u32 limit);

            std::string debug() const;

            Snapshot *acquireSnapshot();

            void releaseSnapshot(Snapshot *snapshot);

            void build(Snapshot *snapshot);


            void buildCaptured(i32 x, i32 y, i32 z, u32 version, bool urgent, u64 sequence, const u8 *const data[LAYERS],
                               const u32 counts[LAYERS], const OpaqueMask &opaque, int opaqueCount);

            u32 attachClones(Snapshot *snapshot, i32 x, i32 y, i32 z, u32 present);

            void commitClones(Snapshot *snapshot, u32 copied, u32 sky);

        private:
            Section *at(i32 x, i32 y, i32 z);

            Section *slot(i32 x, i32 y, i32 z);

            void recenter(double x, double z);

            void reset(Section &section, i32 x, i32 y, i32 z);

            std::size_t slotIndex(const Section &section) const;

            void submitCull(i32 originX, i32 originY, i32 originZ, bool smart);

            bool acceptCull(std::unique_ptr<CullResult> result);

            const std::vector<u32> *candidates(i32 originX, i32 originY, i32 originZ) const;

            void releaseGeometry(Section &section);

            void refresh(const Section &section);

            void returnSchedule();

            void forget(u32 layerIndex, u32 buffer, u32 first, u32 slot);

            void settle(u32 layerIndex);

            bool frustumVisible(const Section &section) const;

            bool frustumVisible(const Section &section, double originX, double originY, double originZ) const;

            void computeFrustum();

            void apply(MeshResult &result);

            void deliver(std::unique_ptr<MeshResult> result, u32 units, i32 sectionX, i32 sectionY, i32 sectionZ, bool urgent, u64 sequence);

            Renderer &renderer;
            std::unique_ptr<VertexArena> arena;
            u32 arenaUnits = 1;
            std::unique_ptr<StagingPool> staging;
            std::unique_ptr<VertexArena> indexArena;

            struct SortJob {
                i32 x, y, z;
                u32 token;
                std::shared_ptr<const std::vector<float> > centroids;
                float cameraX, cameraY, cameraZ;
            };

            struct SortResult {
                i32 x, y, z;
                u32 token;
                u32 indexCount;
                StagedData indices;
            };

            void sortWork();

            void applySorts();

            std::mutex sortLock;
            std::condition_variable sortWake;
            std::deque<SortJob> sortJobs;
            std::vector<SortResult> sortResults;
            bool sortStopping = false;
            u32 sortGeneration = 0;
            std::thread sortThread;

            struct CloneEntry {
                std::shared_ptr<const SectionClone> data;
                u64 serial;
            };

            static constexpr std::size_t MAX_CLONES = 4096;
            std::unordered_map<u64, CloneEntry> clones;
            std::deque<std::pair<u64, u64> > cloneOrder;
            u64 cloneSerial = 0;
            u64 dirtyCounter = 0;

            std::mutex publishLock;
            std::vector<i32> publishedVisible;
            std::vector<i32> gameVisible;
            std::vector<i32> publishedSchedule;
            std::vector<i32> scheduleScratch;
            std::string publishedDebug;
            std::atomic<bool> debugWanted{false};
            std::atomic<u32> drawnLayers[LAYERS]{};
            std::shared_ptr<const Tables> tables;
            mutable std::mutex tablesLock;

            i32 viewDistance = 0;
            i32 size = 0;
            std::vector<Section> sections;
            i32 centerX = INT32_MIN, centerZ = INT32_MIN;

            double cameraX = 0, cameraY = 0, cameraZ = 0;
            double eyeX = 0, eyeY = 0, eyeZ = 0;
            float planes[6][4] = {};
            u32 frame = 0;

            // no longer filled, as visibleSlots is the list
            std::vector<Section *> visible;
            std::vector<Section *> layerVisible[LAYERS];
            std::vector<Section *> shadowLayers[LAYERS];
            bool shadowView = false;
            // above 0 while a shader pack draws shadows, where sections behind the camera count too
            i32 shadowSetups = 0;
            double shadowX = 0, shadowY = 0, shadowZ = 0;
            std::vector<i32> visibleCoordinates;
            std::vector<GraphNode> graphNodes;
            u64 graphVersion = 1;
            u64 submittedVersion = 0;
            i32 submittedX = INT32_MIN, submittedY = INT32_MIN, submittedZ = INT32_MIN;
            bool submittedSmart = true;
            bool listDirty = true;
            std::unique_ptr<CullResult> cullResult;
            struct DrawRange {
                u32 buffer;
                u32 first;
                u32 count;
            };
            static constexpr u32 BRIDGE_VERTICES = 1024;
            std::vector<DrawRange> drawRanges;

            // what the passes of each frame read about a section, kept apart from Section so that they stay in cache
            struct Hot {
                i32 x = 0, z = 0;
                // the setup pass (Terrain::frame) that last found this section visible
                u32 drawnFrame = 0;
                u8 y = 0;
                u8 valid = 0;
                // currently has vertices
                u8 layers : LAYERS = 0;
                // already in layerVisible for drawnFrame, even while empty
                u8 listed : LAYERS = 0;
                // dirty and not being built, so the scheduler should take it
                u8 pending = 0;
            };

            // one opaque layer of one section, in vertex buffer order, so that draws come out already sorted
            struct Ordered {
                u32 buffer;
                u32 first;
                // DEAD once the geometry was released
                u32 slot;
                u32 quads[BUCKETS];
                MeshBounds bounds;
            };

            static constexpr u32 DEAD = ~0u;
            static constexpr std::size_t SETTLE_TAIL = 48;
            static constexpr u32 SETTLE_DEAD = 256;
            std::vector<Hot> hot;
            std::vector<u32> visibleSlots;
            // sorted up to orderedSorted, then recent uploads in any order
            std::vector<Ordered> ordered[LAYERS];
            std::vector<Ordered> orderedScratch;
            std::size_t orderedSorted[LAYERS] = {};
            u32 orderedDead[LAYERS] = {};
            bool scheduleStale = true;
            std::atomic<i32> buildSize{0};
            const std::vector<u32> *activeList = nullptr;
            float lastClip[16] = {};
            SetupParameters lastParameters{};
            KeptView keptView;
            Light lights[MAX_LIGHTS]{};
            u32 lightCount = 0;

            std::mutex resultsLock;
            std::vector<std::unique_ptr<MeshResult> > results;
            std::mutex snapshotsLock;
            std::vector<Snapshot *> snapshots;
            std::mutex cameraLock;
            float buildCamera[3] = {};

            u32 drawnLastFrame = 0;
            u64 uploadedBytes = 0;
            Culler culler;
        };
    } // namespace terrain

    using terrain::Terrain;
} // namespace at
