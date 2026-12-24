#type vertex
#version 330 core
layout (location = 0) in vec3 aPos;
layout (location = 1) in vec3 aNormal;
layout (location = 2) in vec2 aTexCoords;
layout (location = 3) in vec4 aTint;

uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;

out vec3 fWorldPos;
out vec3 fNormal;
out vec2 fTexCoords;
out vec4 fTint;
out float fViewDepth;

void main()
{
    fWorldPos = aPos;
    fNormal = aNormal;
    fTexCoords = aTexCoords;
    fTint = aTint;
    vec4 view = viewMatrix * vec4(aPos, 1.0);
    fViewDepth = -view.z;
    gl_Position = projectionMatrix * view;
}

#type fragment
#version 330 core

in vec3 fWorldPos;
in vec3 fNormal;
in vec2 fTexCoords;
in vec4 fTint;
in float fViewDepth;

uniform sampler2D uTexture;

#include "lighting.glsl"
#include "srgb.glsl"

out vec4 color;

const float ROUGHNESS = 0.9;
const float MIN_ALPHA = 0.004;

void main()
{
    vec4 texel = texture(uTexture, fTexCoords);
    float alpha = texel.a * fTint.a;
    if (alpha < MIN_ALPHA) discard;

    vec3 albedo = srgbToLinear(texel.rgb * fTint.rgb);
    vec3 N = normalize(fNormal);
    vec3 V = normalize(uCameraPos - fWorldPos);
    vec3 F0 = vec3(0.04);
    vec3 lit = ambientLighting(N, V, F0, albedo, ROUGHNESS, 0.0, 1.0)
        + sunLighting(fWorldPos, fViewDepth, N, V, N, F0, albedo, ROUGHNESS, 0.0)
        + localLighting(fWorldPos, N, V, N, F0, albedo, ROUGHNESS, 0.0);
    color = vec4(applyFog(toneMap(lit), uCameraPos, fWorldPos), alpha);
}
