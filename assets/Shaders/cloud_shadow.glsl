#type vertex
#version 330 core
layout (location = 0) in vec2 aPos;

out vec2 fXz;

// The map's corner on the base of the layer, drifting with the clouds, and its side in metres
uniform vec4 uShadowArea;

void main() {
    fXz = uShadowArea.xy + (aPos * 0.5 + 0.5) * uShadowArea.z;
    gl_Position = vec4(aPos, 0.0, 1.0);
}

#type fragment
#version 330 core
in vec2 fXz;
// r: how much sunlight passes the layer where it leaves it at its base
layout (location = 0) out vec4 lit;

// xy metres along x and z for each metre climbed towards the sun, z the path length of that climb
uniform vec4 uShadowSlant;
// Metres between two texels
uniform float uFootprint;

#include "cloud_common.glsl"
#include "cloud_density.glsl"

const int STEPS = 16;

void main() {
#ifdef VOLUMETRIC
    float stride = uThickness / float(STEPS);
    float depth = 0.0;
    for (int i = 0; i < STEPS; i++) {
        float y = (float(i) + 0.5) * stride;
        vec2 xz = fXz + uShadowSlant.xy * y;
        depth += cloudDensity(vec3(xz.x, y, xz.y), uFootprint, true);
    }
    depth *= stride * uShadowSlant.z * EXTINCTION;
#else
    float depth = flatDensity(fXz) * 3.0 * flatThickness();
#endif
    lit = vec4(1.0 - (1.0 - exp(-depth)) * uFade);
}
