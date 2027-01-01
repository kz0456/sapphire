#pragma once

#include "render/matrix.h"

#include <algorithm>
#include <cmath>

// the view that the visible sections were last found for, made a little wider and deeper.
//
// finding them takes up to 0.2 ms with a high render distance, and a player who walks or looks around has a new view in
// every frame. as long as all of it is inside this one, the sections found before still include every visible one
namespace at {
    class KeptView {
    public:
        // widens the planes of a view, which point inward and have a length of 1. positions are relative to the camera
        void keep(const float (&exact)[6][4], const float *clip, double x, double y, double z) {
            double corners[8][3];
            valid = findCorners(clip, corners);
            if (!valid) return;
            cameraX = x;
            cameraY = y;
            cameraZ = z;
            double forward[3] = {};
            for (int axis = 0; axis < 3; axis++) {
                for (int i = 0; i < 4; i++) forward[axis] += corners[i + 4][axis] - corners[i][axis];
            }
            const double length = std::sqrt(dot(forward, forward));
            if (!(length > 0)) {
                valid = false;
                return;
            }
            for (double &value: forward) value /= length;
            // how much further away a corner is than the middle of the picture at the same depth
            double slant = 1;
            for (int i = 4; i < 8; i++) {
                const double depth = dot(corners[i], forward);
                if (depth > 0) slant = std::max(slant, std::sqrt(dot(corners[i], corners[i])) / depth);
            }
            for (int plane = 0; plane < 6; plane++) {
                const double normal[3] = {exact[plane][0], exact[plane][1], exact[plane][2]};
                for (int axis = 0; axis < 3; axis++) planes[plane][axis] = static_cast<float>(normal[axis] + forward[axis] * slant * TURN);
                planes[plane][3] = exact[plane][3] + MOVE;
                // the far plane is the least exact one, and there is little behind it
                if (dot(normal, forward) < -0.9) planes[plane][3] += BEHIND;
            }
        }

        // whether everything in this view was inside the kept one
        bool covers(const float *clip, double x, double y, double z) const {
            double corners[8][3];
            if (!valid || !findCorners(clip, corners)) return false;
            const double moved[3] = {x - cameraX, y - cameraY, z - cameraZ};
            for (const auto &corner: corners) {
                for (const auto &plane: planes) {
                    double distance = plane[3];
                    for (int axis = 0; axis < 3; axis++) distance += plane[axis] * (corner[axis] + moved[axis]);
                    if (!(distance >= 0)) return false;
                }
            }
            return true;
        }

        float planes[6][4] = {};

    private:
        // in blocks
        static constexpr float MOVE = 1.0f, BEHIND = 16.0f;
        // about 2 degrees
        static constexpr double TURN = 0.035;

        static double dot(const double *a, const double *b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }

        // the four near corners of the picture, then the four far ones
        static bool findCorners(const float *clip, double (&corners)[8][3]) {
            double m[16], inverse[16];
            std::copy_n(clip, 16, m);
            if (!mat4::invert(m, inverse)) return false;
            for (int i = 0; i < 8; i++) {
                const double x = i & 1 ? 1 : -1, y = i & 2 ? 1 : -1, z = i & 4 ? 1 : -1;
                const double w = inverse[3] * x + inverse[7] * y + inverse[11] * z + inverse[15];
                if (!(w > 0)) return false;
                for (int axis = 0; axis < 3; axis++)
                    corners[i][axis] = (inverse[axis] * x + inverse[4 + axis] * y + inverse[8 + axis] * z + inverse[12 + axis]) / w;
            }
            return true;
        }

        bool valid = false;
        double cameraX = 0, cameraY = 0, cameraZ = 0;
    };
}
