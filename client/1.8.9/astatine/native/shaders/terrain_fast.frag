#version 450
#extension GL_GOOGLE_include_directive : require
#extension GL_EXT_nonuniform_qualifier : require

layout(constant_id = 0) const int TEXTURE_CAPACITY = 1024;
layout(set = 1, binding = 0) uniform sampler2D textures[TEXTURE_CAPACITY];

layout(location = 0) in vec4 vColor;
layout(location = 1) in vec2 vTexCoord;

#include "grade.glsl"

layout(location = 0) out vec4 outColor;

#ifdef NO_DISCARD
layout(early_fragment_tests) in;
#endif

void main() {
    vec4 texel = texture(textures[nonuniformEXT(atlas)], vTexCoord);
#ifndef NO_DISCARD
    if (alphaFunction == 4) {
        if (texel.a <= alphaReference) discard;
    } else if (alphaFunction != 7) {
        bool pass;
        switch (alphaFunction) {
            case 0: pass = false; break;
            case 1: pass = texel.a < alphaReference; break;
            case 2: pass = texel.a == alphaReference; break;
            case 3: pass = texel.a <= alphaReference; break;
            case 5: pass = texel.a != alphaReference; break;
            case 6: pass = texel.a >= alphaReference; break;
            default: pass = true; break;
        }
        if (!pass) discard;
    }
#endif
    outColor = vec4(mix(fogColor, texel.rgb * vColor.rgb, vColor.a), texel.a);
    if (layerPaint != 0) {
        outColor.rgb = graded(outColor.rgb, 1.0);
        // Water: multiplied here and not by the blending, where strong colors would be cut off first
        if (layerPaint == 2) outColor.rgb *= outColor.a;
    }
}
