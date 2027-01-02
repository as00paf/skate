#type vertex
#version 330 core
layout (location = 0) in vec2 aPos;

out vec3 fNear;
out vec3 fFar;
out vec2 fUv;

uniform mat4 uInvViewProj;

vec3 unproject(vec2 ndc, float z) {
    vec4 p = uInvViewProj * vec4(ndc, z, 1.0);
    return p.xyz / p.w;
}

// At the far plane: without a readable scene depth the depth test alone keeps the clouds to the sky
void main() {
    fNear = unproject(aPos, -1.0);
    fFar = unproject(aPos, 1.0);
    fUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 1.0, 1.0);
}

#type fragment
#version 330 core
in vec3 fNear;
in vec3 fFar;
in vec2 fUv;
out vec4 color;

uniform mat4 uInvViewProj;
uniform sampler2D uCloudLayer;
uniform sampler2D uCloudInfo;
uniform sampler2D uSceneDepth;
// 1: draws over the scene, whose depth uSceneDepth holds; 0: draws over the sky
uniform int uDepthClip;

#include "cloud_common.glsl"

float sceneDistance() {
    if (uDepthClip == 0) return NO_SCENE;
    float depth = texture(uSceneDepth, fUv).r;
    if (depth >= 1.0) {
        // An edge: the copied sample is sky, the samples drawn here are not
        ivec2 pixel = ivec2(gl_FragCoord.xy);
        ivec2 last = textureSize(uSceneDepth, 0) - 1;
        for (int i = 0; i < 4; i++) {
            int side = (i / 2) * 2 - 1;
            ivec2 offset = i % 2 == 0 ? ivec2(side, 0) : ivec2(0, side);
            depth = min(depth, texelFetch(uSceneDepth, clamp(pixel + offset, ivec2(0), last), 0).r);
        }
    }
    return sceneKilometres(uInvViewProj, fUv, depth);
}

void main() {
    float scene = sceneDistance();
    if (scene < NO_SCENE) {
        vec2 segment = shellSegment(uCameraPos.y - uGroundHeight, normalize(fFar - fNear).y);
        if (segment.x < 0.0 || scene * 1000.0 <= segment.x) discard;
    }
    ivec2 size = textureSize(uCloudLayer, 0);
    vec2 at = fUv * vec2(size);
    ivec2 centre = ivec2(floor(at));
    vec2 part = fract(at) - 0.5;
    vec4 sum = vec4(0.0);
    float total = 0.0;
    // A quadratic B-spline over 3x3 texels
    for (int i = 0; i < 9; i++) {
        ivec2 offset = ivec2(i % 3, i / 3) - 1;
        ivec2 texel = clamp(centre + offset, ivec2(0), size - 1);
        vec2 beside = 0.5 * (0.5 + part * vec2(offset)) * (0.5 + part * vec2(offset));
        vec2 near = mix(beside, 0.75 - part * part, equal(offset, ivec2(0)));
        // Texels that marched to about the depth of this pixel; the small rest keeps the sum above 0
        float marched = min(texelFetch(uCloudInfo, texel, 0).g, NO_SCENE);
        float alike = 1.0 / (1e-3 + abs(marched - scene) / min(marched, scene));
        float w = (near.x * near.y + 1e-3) * alike;
        sum += texelFetch(uCloudLayer, texel, 0) * w;
        total += w;
    }
    color = sum / total;
    if (color.a <= 0.0) discard;
}
