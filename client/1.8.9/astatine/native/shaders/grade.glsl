// Color Grading while some things keep their own colors (see FinalPicture.java)
// everything drawn into the game's picture paints its graded color by itself, except what keeps its own
// the copy to the window then only does the gamma

layout(push_constant) uniform Layer {
    // for terrain, the same for a whole layer
    // as outputs of the vertex shader these would be set up again for every triangle
    vec3 fogColor;
    float alphaReference;
    int atlas;
    int alphaFunction;
    int layerPaint;
    // the grade before its gamma: three weights and an offset for each color
    vec4 gradeRed;
    vec4 gradeGreen;
    vec4 gradeBlue;
    float gradeGamma;
};

vec3 graded(vec3 color, float offset) {
    return vec3(dot(gradeRed.rgb, color), dot(gradeGreen.rgb, color), dot(gradeBlue.rgb, color)) +
           offset * vec3(gradeRed.a, gradeGreen.a, gradeBlue.a);
}

// the color that the gamma at the end turns into this one
vec3 kept(vec3 color) {
    return pow(clamp(color, 0.0, 1.0), vec3(gradeGamma));
}
