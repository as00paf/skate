// @skate-contract 1
// ----------------------------------------------------------------------------
// Impostor bake (REN-29 §4.3): one view of a foliage type's last LOD, unlit, into one atlas tile.
// uBakeMode 0: albedo and alpha (the material's base colour, as the mesh shader computes it before lighting);
// 1: the object-space normal, encoded 0..1.
// ----------------------------------------------------------------------------

#type vertex
#version 330 core
layout (location=0) in vec3 aPos;
layout (location=1) in vec2 aTexCoords;
layout (location=2) in vec3 aNormal;
layout (location=4) in vec4 aColor;

uniform mat4 transformationMatrix;
uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
uniform float uTextureScale;

out vec2 fTexCoords;
out vec3 fNormal;
out vec4 fColor;

void main()
{
    vec4 worldPos = transformationMatrix * vec4(aPos, 1.0);
    gl_Position = projectionMatrix * viewMatrix * worldPos;
    fTexCoords = aTexCoords * uTextureScale;
    fNormal = mat3(transformationMatrix) * aNormal;
    fColor = aColor;
}

#type fragment
#version 330 core
in vec2 fTexCoords;
in vec3 fNormal;
in vec4 fColor;

uniform sampler2D u_BaseColorTexture;
uniform vec4 uBaseColor;
uniform float u_BaseColorFactor;
uniform bool uHasBaseColorTexture;
uniform bool u_BaseColorTextureSrgb;
uniform int u_AlphaMode; // 0: OPAQUE, 1: MASK, 2: BLEND
uniform float u_AlphaCutoff;
uniform int uBakeMode;
uniform bool uVertexColorTint; // false for TREE wind models: their vertex colours are wind weights

#include "srgb.glsl"

out vec4 color;

void main()
{
    vec4 albedo = uBaseColor * u_BaseColorFactor;
    if (uVertexColorTint) albedo *= fColor;
    // Linear like the mesh shader's albedo (uBaseColor arrives linear), written back as sRGB: the atlas is an image,
    // decoded again where the impostor is drawn
    if (uHasBaseColorTexture) {
        vec4 s = texture(u_BaseColorTexture, fTexCoords);
        albedo *= vec4(u_BaseColorTextureSrgb ? s.rgb : srgbToLinear(s.rgb), s.a);
    }
    if (u_AlphaMode != 0 && albedo.a < max(u_AlphaCutoff, 0.05)) discard;
    vec3 n = normalize(gl_FrontFacing ? fNormal : -fNormal);
    color = uBakeMode == 0 ? vec4(linearToSrgb(albedo.rgb), 1.0) : vec4(n * 0.5 + 0.5, 1.0);
}
