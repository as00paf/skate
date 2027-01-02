// @skate-contract 3
#type vertex
#version 330 core
// Per-vertex: unit quad corner in [-0.5, 0.5]
layout (location = 0) in vec2 aCorner;
// Per-instance (divisor 1)
layout (location = 1) in vec4 aPosSize;   // xyz = world position, w = size
layout (location = 2) in vec4 aColor;
layout (location = 3) in vec4 aUvRect;    // u0, v0 (top edge), width, height

uniform mat4 uProjection;
uniform mat4 uView;
uniform float uSoftness; // particle sizes; 0: hard edges

out vec4 fColor;
out vec2 fTexCoords;
out vec2 fLocal;
out vec3 fWorldPos;
flat out float fSoftDistance;

#ifdef LIT
uniform float uLitBrightness;
flat out vec3 fLight; // one value per particle, taken at its centre

#include "lighting.glsl"

// Share of the light arriving from one direction that a particle sends to the camera, whatever the angle: the average
// over a sphere of wrapped diffuse, for a puff has no surface to face the light with.
const float SCATTER = 0.5;

vec3 particleLight(vec3 center)
{
    vec3 toSun = normalize(-uSunDirection + vec3(0.0, 1e-6, 0.0));
    vec3 direct = uSunColor * sunShadow(center, -(uView * vec4(center, 1.0)).z, toSun, toSun);
    for (int n = 0; n < uObjLightCount && n < MAX_LIGHTS_PER_OBJECT; ++n) {
        int idx = uObjLights[n];
        if (idx < 0 || idx >= uLightCount) continue;
        Light l = uLights[idx];
        vec3 toLight = l.positionRange.xyz - center;
        float dist = max(length(toLight), 1e-4);
        vec3 L = toLight / dist;
        bool isPoint = l.colorType.w < 0.5;
        float reach = 1.0 / (l.attenuation.x + l.attenuation.y * dist + l.attenuation.z * dist * dist);
        if (!isPoint) reach *= coneFalloff(L, l.directionCos.xyz, l.directionCos.w, l.attenuation.w);
        if (reach <= 0.0) continue;
        direct += l.colorType.rgb * reach * localShadow(center, idx, l.positionRange.xyz, isPoint, L, L);
    }
    vec3 ambient = uAmbientLight;
    // From above: the sky's lower half is fog colour, not the ground, and a puff then matches the ground it rises from
    if (uEnvEnabled == 1) ambient += iblIrradiance(vec3(0.0, 1.0, 0.0)) / PI * uEnvSkyLight;
    return ambient + direct * SCATTER / PI;
}
#endif

void main()
{
    // Camera right/up are the first two rows of the view rotation, so quads always face the camera
    vec3 right = vec3(uView[0][0], uView[1][0], uView[2][0]);
    vec3 up = vec3(uView[0][1], uView[1][1], uView[2][1]);
    vec3 world = aPosSize.xyz + (right * aCorner.x + up * aCorner.y) * aPosSize.w;

    fColor = aColor;
    fWorldPos = world;
    fSoftDistance = uSoftness * aPosSize.w;
    fLocal = aCorner;
#ifdef LIT
    fLight = particleLight(aPosSize.xyz) * uLitBrightness;
#endif
    fTexCoords = vec2(aUvRect.x + (aCorner.x + 0.5) * aUvRect.z, aUvRect.y + (0.5 - aCorner.y) * aUvRect.w);
    gl_Position = uProjection * uView * vec4(world, 1.0);
}

#type fragment
#version 330 core

in vec4 fColor;
in vec2 fTexCoords;
in vec2 fLocal;
in vec3 fWorldPos;
flat in float fSoftDistance;

uniform sampler2D uTexture;
uniform sampler2D uSceneDepth;
uniform mat4 uInverseProjection;
uniform int uHasTexture;
uniform int uAdditive;
uniform vec3 uCameraPos;

#include "fog.glsl"
#include "scene_depth.glsl"

#ifdef LIT
#include "tone.glsl"
#include "srgb.glsl"
flat in vec3 fLight;
#endif

out vec4 color;

// Distance along the view axis of a [0, 1] depth value; works for perspective and orthographic projections.
float viewDistance(float depth) {
    vec4 v = uInverseProjection * vec4(0.0, 0.0, depth * 2.0 - 1.0, 1.0);
    return -v.z / v.w;
}

void main()
{
    if (uHasTexture == 1) {
        color = fColor * texture(uTexture, fTexCoords);
    } else {
        // No texture: soft round dot
        float d = length(fLocal) * 2.0;
        color = vec4(fColor.rgb, fColor.a * (1.0 - smoothstep(0.4, 1.0, d)));
    }
    if (fSoftDistance > 0.0) {
        float scene = viewDistance(min(sceneBehind(uSceneDepth, vec2(0.0)).z, 1.0));
        color.a *= smoothstep(0.0, 1.0, (scene - viewDistance(gl_FragCoord.z)) / fSoftDistance);
    }
    if (color.a < 0.004) discard;
#ifdef LIT
    color.rgb = toneMap(srgbToLinear(color.rgb) * fLight);
#endif
    // Fog like the rest of the scene: blended particles fade to the fog colour, additive ones fade out
    float fog = fogAmount(uCameraPos, fWorldPos);
    if (uAdditive == 1) color.rgb *= 1.0 - fog;
    else color.rgb = mix(color.rgb, uFogColor, fog);
}
