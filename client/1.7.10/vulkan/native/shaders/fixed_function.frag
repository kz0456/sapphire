#version 450
#extension GL_GOOGLE_include_directive : require
#ifdef BINDLESS
#extension GL_EXT_nonuniform_qualifier : require
#endif

#include "fixed_function.glsl"
#include "grade.glsl"

#ifdef BINDLESS
layout(constant_id = 0) const int TEXTURE_CAPACITY = 1024;
layout(set = 1, binding = 0) uniform sampler2D textures[TEXTURE_CAPACITY];
#define SAMPLER0 textures[nonuniformEXT(vTextures.x)]
#define SAMPLER1 textures[nonuniformEXT(vTextures.y)]
#else
layout(set = 1, binding = 0) uniform sampler2D texture0;
layout(set = 2, binding = 0) uniform sampler2D texture1;
#define SAMPLER0 texture0
#define SAMPLER1 texture1
#endif

#ifdef FLAT
layout(location = 0) flat in vec4 vColor;
#else
layout(location = 0) in vec4 vColor;
#endif
layout(location = 1) in vec4 vTexCoord0;
layout(location = 2) in vec4 vTexCoord1;
layout(location = 3) in vec3 vEye;
layout(location = 4) flat in ivec4 vTextures;
layout(location = 5) flat in vec4 vParameters;

layout(location = 0) out vec4 outColor;

#ifdef NO_DISCARD

// are rejected before the fragment shader runs instead of after.
layout(early_fragment_tests) in;
#endif

vec2 project(vec4 coordinate, bool clampS, bool clampT) {
    vec2 uv = coordinate.xy / coordinate.w;
    if (clampS) {
        uv.x = clamp(uv.x, 0.0, 1.0);
    }
    if (clampT) {
        uv.y = clamp(uv.y, 0.0, 1.0);
    }
    return uv;
}

bool passes(int function, float alpha, float reference) {
    switch (function) {
        case 0: return false;
        case 1: return alpha < reference;
        case 2: return alpha == reference;
        case 3: return alpha <= reference;
        case 4: return alpha > reference;
        case 5: return alpha != reference;
        case 6: return alpha >= reference;
    }
    return true;
}

void main() {
    environmentIndex = vTextures.w;
    int flags = vTextures.z;
    int paint = flags >> PAINT_SHIFT & 7;
    vec4 color = vColor;
    vec4 texel0 = vec4(1.0);
    vec4 texel1 = vec4(1.0);
    if ((flags & TEXTURE0) != 0) {
        texel0 = texture(SAMPLER0, project(vTexCoord0, (flags & TEXTURE0_CLAMP_S) != 0, (flags & TEXTURE0_CLAMP_T) != 0));
    }
    if ((flags & TEXTURE1) != 0) {
        texel1 = texture(SAMPLER1, project(vTexCoord1, (flags & TEXTURE1_CLAMP_S) != 0, (flags & TEXTURE1_CLAMP_T) != 0));
    }

    if ((flags & OVERLAY) != 0) {
        vec4 overlay = environment.overlayColor;
        if (paint == PAINT_HURT) {
            vec3 model = clamp(graded(texel0.rgb * color.rgb * texel1.rgb, 1.0), 0.0, 1.0);
            model = pow(model, vec3(1.0 / gradeGamma));
            color = vec4(kept(mix(model, overlay.rgb * texel1.rgb, overlay.a)), texel0.a);
        } else {
            color = vec4(mix(texel0.rgb * color.rgb, overlay.rgb, overlay.a) * texel1.rgb, texel0.a);
        }
    } else {
        color *= texel0;
        color *= texel1;
        if (paint == PAINT_KEEP) color.rgb = kept(color.rgb);
    }

    if ((flags & FOG) != 0) {
        vec4 fog = environment.fogParams;
        float distance = (flags & FOG_RADIAL) != 0 ? length(vEye) : abs(vEye.z);
        float factor;
        switch (environment.flags.z) {
            case FOG_LINEAR: factor = (fog.y - distance) * fog.w; break;
            case FOG_EXP: factor = exp(-fog.z * distance); break;
            default: factor = exp(-(fog.z * distance) * (fog.z * distance)); break;
        }
        vec3 fogged = environment.fogColor.rgb;
        if (paint >= PAINT_KEEP) fogged = clamp(graded(fogged, 1.0), 0.0, 1.0);
        color.rgb = mix(fogged, color.rgb, clamp(factor, 0.0, 1.0));
    }

#ifndef NO_DISCARD
    if ((flags & ALPHA_TEST) != 0 && !passes((flags >> ALPHA_FUNCTION_SHIFT) & 7, color.a, vParameters.x)) {
        discard;
    }
#endif
    if (paint != 0 && paint < PAINT_KEEP) {
        // This blending multiplies the color with itself
        if (paint == PAINT_SQUARED) color.rgb = sqrt(max(graded(color.rgb * color.rgb, 0.0), 0.0));
        else color.rgb = graded(color.rgb, paint == PAINT_LIGHT ? 0.0 : paint == PAINT_PREMULTIPLIED ? color.a : 1.0);
    }
    // The gamma at the end would make a dark see-through box, like a nametag's, lighter
    if (paint == PAINT_KEEP) color.a = 1.0 - pow(1.0 - clamp(color.a, 0.0, 1.0), gradeGamma);
    outColor = color;
}
