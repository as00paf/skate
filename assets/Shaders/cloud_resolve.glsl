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

void main() {
    fNear = unproject(aPos, -1.0);
    fFar = unproject(aPos, 1.0);
    fUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}

#type fragment
#version 330 core
in vec3 fNear;
in vec3 fFar;
in vec2 fUv;

// As cloud_march.glsl writes them; info.b counts the samples a pixel holds
layout (location = 0) out vec4 cloud;
layout (location = 1) out vec4 info;

uniform mat4 uInvViewProj;
uniform mat4 uPreviousViewProj;
uniform sampler2D uCloudLayer;
uniform sampler2D uCloudInfo;
uniform sampler2D uHistory;
uniform sampler2D uHistoryInfo;
uniform sampler2D uSceneDepth;
// Half a texel of the resolved layer
uniform vec2 uSceneTexel;
// The texel of each 2x2 block that was marched this frame
uniform vec2 uPhase;
// How far the wind moved the clouds since the last frame, as an offset back to where they were
uniform vec2 uDrift;
// 0: there is no last frame to reuse
uniform int uHistoryValid;

#include "cloud_common.glsl"

// Marched samples a pixel averages at most, and what a guess from its neighbours counts as
const float SAMPLES = 8.0;
const float GUESS = 0.15;
// Scene distances further apart than this belong to different things
const float SAME_SCENE = 0.1;
// Lets the history leave the range of its neighbours by this much of that range
const float SLACK = 0.25;
const ivec2 CROSS[5] = ivec2[5](ivec2(0, 0), ivec2(-1, 0), ivec2(1, 0), ivec2(0, -1), ivec2(0, 1));

float sceneGap(float a, float b) {
    return abs(a - b) / max(min(a, b), 1e-4);
}

void main() {
    float scene = sceneKilometres(uInvViewProj, fUv, farthestDepth(uSceneDepth, fUv, uSceneTexel));
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    ivec2 block = pixel / 2;
    ivec2 last = textureSize(uCloudLayer, 0) - 1;
    bool marched = pixel - block * 2 == ivec2(uPhase);

    vec4 sum = vec4(0.0);
    vec4 low = vec4(1e4);
    vec4 high = vec4(0.0);
    float total = 0.0;
    float away = 0.0;
    float awayTotal = 0.0;
    for (int i = 0; i < 5; i++) {
        ivec2 texel = clamp(block + CROSS[i], ivec2(0), last);
        vec4 c = texelFetch(uCloudLayer, texel, 0);
        vec2 at = texelFetch(uCloudInfo, texel, 0).rg;
        float gap = sceneGap(at.g, scene);
        vec2 off = (vec2(texel * 2) + uPhase - vec2(pixel)) * 0.5;
        float w = exp(-2.0 * dot(off, off)) / (1e-3 + gap);
        sum += c * w;
        total += w;
        away += at.r * w * (c.a + 1e-3);
        awayTotal += w * (c.a + 1e-3);
        if (gap < SAME_SCENE) {
            low = min(low, c);
            high = max(high, c);
        }
    }
    vec4 current = marched ? texelFetch(uCloudLayer, min(block, last), 0) : sum / total;
    float distanceToCloud = away / awayTotal;
    low = min(low, current);
    high = max(high, current);

    vec4 history = vec4(0.0);
    float samples = 0.0;
    vec3 point = uCameraPos + normalize(fFar - fNear) * distanceToCloud * 1000.0 + vec3(uDrift.x, 0.0, uDrift.y);
    vec4 clip = uPreviousViewProj * vec4(point, 1.0);
    if (uHistoryValid == 1 && clip.w > 0.0) {
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        if (uv.x >= 0.0 && uv.x < 1.0 && uv.y >= 0.0 && uv.y < 1.0) {
            vec4 was = texelFetch(uHistoryInfo, ivec2(uv * vec2(textureSize(uHistoryInfo, 0))), 0);
            if (sceneGap(was.g, scene) < SAME_SCENE) {
                history = textureLod(uHistory, uv, 0.0);
                samples = was.b;
            }
        }
    }
    vec4 slack = (high - low) * SLACK;
    history = clamp(history, max(low - slack, vec4(0.0)), high + slack);

    float worth = marched ? 1.0 : GUESS;
    samples = min(samples + worth, SAMPLES);
    cloud = mix(history, current, min(worth / samples, 1.0));
    info = vec4(distanceToCloud, scene, samples, 0.0);
}
