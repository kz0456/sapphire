#version 450

// Camera motion blur: every pixel is averaged along the path it takes on the screen during the exposure.

layout(push_constant) uniform Motion {
    // How far the clip position of a still world point moves during the exposure: x, y and w of (turn * n + travel / distance),
    // for n = (x, y, depth, 1) on the screen
    vec4 turnX;
    vec4 turnY;
    vec4 turnW;
    // xyz: travel, w: the longest blur as a part of the screen
    vec4 travel;
    // 1 / distance = x * depth + y; zw: the picture's size
    vec4 depthSize;
    // x: most samples, y: shift of the noise, z: 1 when there is a depth buffer
    vec4 look;
} motion;

layout(set = 0, binding = 0) uniform sampler2D scene;
layout(set = 0, binding = 1) uniform sampler2D worldDepth;

layout(location = 0) out vec4 color;

const float SKY = 0.99999;

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec2 size = motion.depthSize.zw;
    vec2 uv = gl_FragCoord.xy / size;
    vec4 n = vec4(uv * 2.0 - 1.0, 1.0, 1.0);
    float nearness = 0.0;
    if (motion.look.z > 0.5) {
        float depth = texelFetch(worldDepth, pixel, 0).r;
        if (depth < SKY) {
            n.z = depth;
            nearness = motion.depthSize.x * depth + motion.depthSize.y;
        }
    }
    vec3 moved = vec3(dot(motion.turnX, n), dot(motion.turnY, n), dot(motion.turnW, n)) + motion.travel.xyz * nearness;
    vec2 path = (moved.xy - n.xy * moved.z) * 0.5;

    float longest = motion.travel.w;
    float reach = length(path);
    if (reach > longest) {
        path *= longest / reach;
        reach = longest;
    }
    float pixels = length(path * size);
    // Also taken when the path is not a number
    if (!(pixels >= 1.0)) {
        color = vec4(texelFetch(scene, pixel, 0).rgb, 1.0);
        return;
    }

    // More samples for a longer blur, but never more than one per pixel. Fewer than four would leave the edges jagged
    int count = max(int(min(clamp(motion.look.x * reach / longest, 4.0, motion.look.x), pixels)), 2);
    // Interleaved gradient noise (Jimenez 2014) moves the samples a little per pixel and frame, so they never show as copies
    float noise = fract(52.9829189 * fract(dot(gl_FragCoord.xy + motion.look.y, vec2(0.06711056, 0.00583715))));
    vec3 sum = vec3(0.0);
    float total = 0.0;
    for (int i = 0; i < count; i++) {
        float along = (float(i) + noise) / float(count) - 0.5;
        float weight = 1.0 - 2.0 * abs(along);
        sum += textureLod(scene, uv + path * along, 0.0).rgb * weight;
        total += weight;
    }
    color = vec4(total > 0.0 ? sum / total : texelFetch(scene, pixel, 0).rgb, 1.0);
}
