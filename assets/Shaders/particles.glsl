// @skate-contract 1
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
        float scene = viewDistance(texelFetch(uSceneDepth, ivec2(gl_FragCoord.xy), 0).r);
        color.a *= smoothstep(0.0, 1.0, (scene - viewDistance(gl_FragCoord.z)) / fSoftDistance);
    }
    if (color.a < 0.004) discard;
    // Fog like the rest of the scene: blended particles fade to the fog colour, additive ones fade out
    float fog = fogAmount(uCameraPos, fWorldPos);
    if (uAdditive == 1) color.rgb *= 1.0 - fog;
    else color.rgb = mix(color.rgb, uFogColor, fog);
}
