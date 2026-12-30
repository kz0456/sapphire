#pragma once

#include "terrain/tables.h"
#include "terrain/vertex.h"

#include <algorithm>

namespace at::terrain {
    // bounds belong to the exact packed vertices of an uploaded layer
    // keep the 15-bit coordinates until draw time, so that the culling planes and the terrain vertex shaders agree
    // after quantization
    struct MeshBounds {
        static constexpr u16 UNKNOWN = 0xffff;
        u16 low[3] = {UNKNOWN, UNKNOWN, UNKNOWN};
        u16 high[3] = {};
        u16 limit[6] = {UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN};

        static MeshBounds measure(const Vertex *vertices, u32 count, const u32 (&quads)[BUCKETS]) {
            MeshBounds bounds;
            u32 first = 0;
            for (u32 bucket = 0; bucket < BUCKETS; bucket++) {
                if (quads[bucket] > (count - first) / 4) return {};
                const u32 end = first + quads[bucket] * 4;
                // down/up, north/south, west/east, where the last bucket has no facing
                const u32 axis = (bucket / 2 + 1) % 3;
                const u32 u = (axis + 1) % 3, v = (axis + 2) % 3;
                const bool positive = (bucket & 1) != 0;
                bool aligned = bucket != UNASSIGNED && first < end;
                u16 limit = positive ? UNKNOWN : 0;
                for (; first < end; first += 4) {
                    i32 p[4][3];
                    for (u32 i = 0; i < 4; i++) {
                        const Vertex &vertex = vertices[first + i];
                        p[i][0] = vertex.a & 0x7fff;
                        p[i][1] = (vertex.a >> 15) & 0x7fff;
                        p[i][2] = vertex.b & 0x7fff;
                        for (u32 j = 0; j < 3; j++) {
                            auto value = static_cast<u16>(p[i][j]);
                            bounds.low[j] = std::min(bounds.low[j], value);
                            bounds.high[j] = std::max(bounds.high[j], value);
                        }
                    }
                    if (!aligned) continue;
                    // the mesher accepts nearly axial normals
                    // only tighten a bucket if both indexed triangles of every quad are exactly axial and face the
                    // advertised direction
                    auto faces = [&](int b, int c) {
                        i32 area = (p[b][u] - p[0][u]) * (p[c][v] - p[0][v])
                                 - (p[b][v] - p[0][v]) * (p[c][u] - p[0][u]);
                        return positive ? area > 0 : area < 0;
                    };
                    auto value = static_cast<u16>(p[0][axis]);
                    aligned = p[1][axis] == value && p[2][axis] == value && p[3][axis] == value &&
                              faces(1, 2) && faces(2, 3);
                    limit = positive ? std::min(limit, value) : std::max(limit, value);
                }
                if (aligned) bounds.limit[bucket] = limit;
            }
            if (first != count) return {};
            return bounds;
        }

        static constexpr float position(u16 value) { return value * (1.0f / 1024.0f) - 8.0f; }

        // a perspective eye determines facing only for an affine view that is not mirrored
        // lens shifts in projection[8..9] are fine, but orthographic, translated and reflected projections are not
        static bool perspective(const float *p, const float *m) {
            if (p[3] != 0 || p[7] != 0 || p[11] >= 0 || p[15] != 0 || p[12] != 0 || p[13] != 0 ||
                p[0] * p[5] <= p[1] * p[4] || m[3] != 0 || m[7] != 0 || m[11] != 0 || m[15] != 1) return false;
            float det = m[0] * (m[5] * m[10] - m[6] * m[9]) - m[4] * (m[1] * m[10] - m[2] * m[9])
                      + m[8] * (m[1] * m[6] - m[2] * m[5]);
            return det > 0.001f;
        }

        bool visible(u32 bucket, double eye) const {
            if (bucket == UNASSIGNED || limit[bucket] == UNKNOWN) return true;
            // keep nearly edge-on surfaces through small view and rasterization rounding differences
            double plane = position(limit[bucket]);
            return (bucket & 1) ? eye >= plane - 0.125 : eye <= plane + 0.125;
        }

        bool outside(const float (&planes)[6][4], float x, float y, float z) const {
            if (low[0] == UNKNOWN) return false;
            const float minX = x + position(low[0]), maxX = x + position(high[0]);
            const float minY = y + position(low[1]), maxY = y + position(high[1]);
            const float minZ = z + position(low[2]), maxZ = z + position(high[2]);
            for (const auto &p: planes) {
                float distance = p[0] * (p[0] > 0 ? maxX : minX) + p[1] * (p[1] > 0 ? maxY : minY) +
                                 p[2] * (p[2] > 0 ? maxZ : minZ) + p[3];
                if (distance < -0.125f) return true;
            }
            return false;
        }
    };
} // namespace at::terrain
