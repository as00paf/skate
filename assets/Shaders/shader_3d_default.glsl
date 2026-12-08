// @skate-contract 1
// ----------------------------------------------------------------------------
// PBR 3D Shader - Main Rendering Pipeline
// ----------------------------------------------------------------------------
// Handles:
// - Skeletal Skinning (up to 4 bone influences)
// - PBR (Metallic-Roughness) lighting model
// - Normal Mapping (TBN Space)
// - Lighting (shared lighting.glsl: sun, lights, shadows, IBL)
// - Fog (shared fog.glsl: linear/exp/exp2 + height fog)
// - HDR Tonemapping & Gamma Correction
// ----------------------------------------------------------------------------

#type vertex
#version 330 core
layout (location=0) in vec3 aPos;      // Local Space (Model coordinates)
layout (location=1) in vec2 aTexCoords;
layout (location=2) in vec3 aNormal;   // Local Space Normal
layout (location=3) in vec3 aTangent;  // Local Space Tangent
layout (location=4) in vec4 aColor;
layout (location=5) in vec2 aTexCoords1;
layout (location=6) in ivec4 aJoints;  // Bone IDs for skinning
layout (location=7) in vec4 aWeights; // Bone weights for skinning

out vec2 fTexCoords;
out vec2 fTexCoords1;
out vec3 fWorldPos;    // World Space Position (Used for lighting)
out vec3 fNormal;      // World Space Normal
out vec4 fColor;
out mat3 fTBN;         // Tangent-Bitangent-Normal matrix for Normal Mapping
out float fViewDepth;  // Distance along the camera's forward axis, used to pick the shadow cascade

uniform mat4 transformationMatrix; // Model-to-World Matrix
#ifdef INSTANCED
// REN-29 §4.1: world matrix rows from the instance stream (VertexLayouts.INSTANCE_TRANSFORM), plus params
layout (location=10) in vec4 aInstanceRow0;
layout (location=11) in vec4 aInstanceRow1;
layout (location=12) in vec4 aInstanceRow2;
layout (location=13) in vec4 aInstanceParams; // tint, random, wind phase, LOD fade
// A function, not a #define: GlslToVulkan hoists every #define above the #ifdefs
mat4 modelMatrix() { return transpose(mat4(aInstanceRow0, aInstanceRow1, aInstanceRow2, vec4(0.0, 0.0, 0.0, 1.0))); }
// Vegetation (REN-29 §4.2): grass thins out between (start, end) metres from the camera; end <= 0 turns it off
uniform vec2 uFoliageFade;
out float fInstanceTint;
out float fLodFade;
#else
mat4 modelMatrix() { return transformationMatrix; }
#endif
uniform mat4 projectionMatrix;     // View-to-Clip Matrix
uniform mat4 viewMatrix;           // World-to-View (Camera) Matrix

uniform float uTextureScale;

const int MAX_BONES = 100;
layout(std140) uniform SkinBlock {
    mat4 u_JointMatrices[MAX_BONES];
};
uniform bool u_HasSkin;

#ifdef WIND
#include "wind.glsl"
#endif

void main()
{
    // --- Skeletal Skinning ---
    // Computes the weighted average of joint matrices in local space.
    mat4 skinMatrix = mat4(1.0);
    if (u_HasSkin) {
        skinMatrix = 
            aWeights.x * u_JointMatrices[aJoints.x] +
            aWeights.y * u_JointMatrices[aJoints.y] +
            aWeights.z * u_JointMatrices[aJoints.z] +
            aWeights.w * u_JointMatrices[aJoints.w];
    }

    // --- Coordinate Transformations ---
    // 1. World Space: Apply skinning then model-to-world transformation
    vec4 worldPos = modelMatrix() * skinMatrix * vec4(aPos, 1.0);
#ifdef WIND
    worldPos.xyz += windDisplacement(worldPos.xyz, modelMatrix()[3].xyz, aPos.y, aColor);
#endif
#ifdef INSTANCED
    fInstanceTint = aInstanceParams.x;
    fLodFade = aInstanceParams.w;
    if (uFoliageFade.y > 0.0) {
        // Distance density falloff: an instance whose random is above the density left collapses to its root
        vec3 cameraPos = -transpose(mat3(viewMatrix)) * viewMatrix[3].xyz;
        vec3 root = modelMatrix()[3].xyz;
        float density = 1.0 - smoothstep(uFoliageFade.x, uFoliageFade.y, distance(root, cameraPos));
        if (aInstanceParams.y >= density) worldPos.xyz = root;
    }
#endif
    fWorldPos = worldPos.xyz;

    // 2. View Space: Transform world coordinates relative to the camera
    vec4 posRelativeToCamera = viewMatrix * worldPos;
    fViewDepth = -posRelativeToCamera.z;

    // 3. Clip Space: Final transformation for rasterization
    gl_Position = projectionMatrix * posRelativeToCamera;
    
    fTexCoords = aTexCoords * uTextureScale;
    fTexCoords1 = aTexCoords1 * uTextureScale;
    fColor = aColor;

    // --- Normal Mapping (TBN Matrix) ---
    // Transform tangent and normal into world space to create the TBN basis.
    // This allows us to perform lighting in world space using normal map details.
    vec3 T = normalize(vec3(modelMatrix() * skinMatrix * vec4(aTangent, 0.0)));
    vec3 N = normalize(vec3(modelMatrix() * skinMatrix * vec4(aNormal, 0.0)));
    T = normalize(T - dot(T, N) * N); // Re-orthogonalize T with respect to N
    vec3 B = cross(N, T);
    fTBN = mat3(T, B, N);
    fNormal = N;
}

#type fragment
#version 330 core

in vec2 fTexCoords;
in vec2 fTexCoords1;
in vec3 fWorldPos;
in vec3 fNormal;
in vec4 fColor;
in mat3 fTBN;
in float fViewDepth;

// --- PBR Textures (glTF 2.0 Standard) ---
uniform sampler2D u_BaseColorTexture;
uniform sampler2D u_NormalMap;
uniform sampler2D u_MetallicRoughnessTexture; // Blue = Metallic, Green = Roughness
uniform sampler2D u_AOTexture;
uniform sampler2D u_EmissiveTexture;

// --- PBR Material Factors ---
uniform vec4 uBaseColor;
uniform vec4 uSurfaceTint; // surface debug view (REN-60): rgb, mix amount; 0 when off
uniform float u_BaseColorFactor;
uniform float u_MetallicFactor;
uniform float u_RoughnessFactor;
uniform vec3 u_EmissiveFactor;
uniform int u_AlphaMode; // 0: OPAQUE, 1: MASK, 2: BLEND
uniform float u_AlphaCutoff;

#ifdef INSTANCED
in float fInstanceTint; // -1..1 per instance (REN-29 §3.2 tintVariation)
in float fLodFade;      // LOD cross-fade: 1 drawn; f in 0..1 fading in; -1 - f fading out (the complementary pixels)
uniform float uFoliageTint;
#endif

// --- Scene lighting: sun, lights, shadows, IBL, fog (lighting.glsl includes fog.glsl) ---
#include "fog.glsl"
#include "lighting.glsl"

// --- Feature Toggles ---
uniform bool uHasBaseColorTexture;
uniform bool u_HasNormalMap;
uniform bool u_HasMetallicRoughnessTexture;
uniform bool u_HasAOTexture;
uniform bool u_HasEmissiveTexture;


out vec4 color;

void main()
{
#ifdef INSTANCED
    // Screen-door LOD cross-fade (REN-29 §4.2): the outgoing LOD keeps exactly the pixels the incoming one drops
    if (fLodFade < 1.0) {
        float d = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(0.06711056, 0.00583715))));
        if (fLodFade >= 0.0 ? d >= fLodFade : d < -fLodFade - 1.0) discard;
    }
#endif
    // 1. Albedo & Alpha Setup
    vec4 baseColorSample = texture(u_BaseColorTexture, fTexCoords);
    vec4 albedo = uBaseColor * u_BaseColorFactor * fColor;
    if (uHasBaseColorTexture) {
        albedo *= baseColorSample;
    }
#ifdef INSTANCED
    // Per-instance variation: brighter or darker, and a little yellower on the bright side
    float tint = uFoliageTint * fInstanceTint;
    albedo.rgb *= 1.0 + 0.5 * tint;
    albedo.rgb = mix(albedo.rgb, albedo.rgb * vec3(1.1, 1.05, 0.75), max(tint, 0.0));
#endif
    albedo.rgb = mix(albedo.rgb, uSurfaceTint.rgb, uSurfaceTint.a);

    float alpha = albedo.a;
    if (u_AlphaMode == 0) { // OPAQUE
        alpha = 1.0;
    } else if (u_AlphaMode == 1) { // MASK
        if (alpha < u_AlphaCutoff) discard;
        alpha = 1.0;
    }

    // 2. Normal Reconstruction (Tangent Space to World Space)
    vec3 N;
    if (u_HasNormalMap) {
        N = texture(u_NormalMap, fTexCoords).rgb;
        N = normalize(N * 2.0 - 1.0);
        N = normalize(fTBN * N);
    } else {
        N = normalize(fNormal);
    }

    vec3 V = normalize(uCameraPos - fWorldPos);
    vec3 geomN = normalize(fNormal); // geometric normal for shadow normal offset (normal maps would add noise)

    // 3. Material Properties
    float metallic = u_MetallicFactor;
    float roughness = u_RoughnessFactor;
    if (u_HasMetallicRoughnessTexture) {
        vec4 mrSample = texture(u_MetallicRoughnessTexture, fTexCoords);
        metallic *= mrSample.b;
        roughness *= mrSample.g;
    }

    float ao = 1.0;
    if (u_HasAOTexture) {
        ao = texture(u_AOTexture, fTexCoords).r;
    }

    vec3 emissive = u_EmissiveFactor;
    if (u_HasEmissiveTexture) {
        emissive *= texture(u_EmissiveTexture, fTexCoords).rgb;
    }

    // 4. Cook-Torrance BRDF calculation
    vec3 F0 = vec3(0.04); 
    F0 = mix(F0, albedo.rgb, metallic);

    vec3 Lo = vec3(0.0);
    
    // --- Sun Light Pass ---
    Lo += sunLighting(fWorldPos, fViewDepth, N, V, geomN, F0, albedo.rgb, roughness, metallic);

    // --- Point and Spot Lights Pass ---
    Lo += localLighting(fWorldPos, N, V, geomN, F0, albedo.rgb, roughness, metallic);

    // 5. Ambient & Final Composition
    vec3 ambient = ambientLighting(N, V, F0, albedo.rgb, roughness, metallic, ao);
    vec3 colorOut = ambient + Lo + emissive;

    // 6. HDR Tonemapping & Gamma Correction
    // Simple Reinhard tonemapping to bring HDR values into [0,1] range.
    colorOut = colorOut / (colorOut + vec3(1.0));

    // Linear to sRGB conversion.
    colorOut = pow(colorOut, vec3(1.0/2.2));

    vec4 finalColor = vec4(colorOut, alpha);

    // 7. Atmospheric fog (fog.glsl), per fragment so large floor triangles fog correctly
    color = vec4(applyFog(finalColor.rgb, uCameraPos, fWorldPos), finalColor.a);
}

    