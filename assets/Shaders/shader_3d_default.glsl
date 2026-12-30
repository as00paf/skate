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
// - Exposure, tone curve (ACES fitted or Reinhard) and gamma (tone.glsl)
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
#ifdef IMPOSTOR
// REN-29 §4.3: the far LOD is a camera-facing quad (aPos.xy in -0.5..0.5 × 0..1) showing the impostor atlas, which
// holds VIEWS views around Y in a row of albedo + alpha and, below, a row of object-space normals
uniform vec3 uImpostorFrame; // tile side and bottom in model units, number of views
out float fImpostorBlend;    // between the nearest two views
out vec3 fImpostorX;         // the instance's X and Z axes in world space (object-space normals to world)
out vec3 fImpostorZ;
#endif
#else
mat4 modelMatrix() { return transformationMatrix; }
#endif
uniform mat4 projectionMatrix;     // View-to-Clip Matrix
uniform mat4 viewMatrix;           // World-to-View (Camera) Matrix

uniform float uTextureScale;

#define MAX_BONES 100 // SkeletonComponent.MAX_BONES; GL ES 3.0 caps it (GlslToGles.ES30_LIMITS)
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
#ifdef IMPOSTOR
    mat4 instance = modelMatrix();
    vec3 impostorRoot = instance[3].xyz;
    float impostorScale = length(instance[0].xyz);
    vec3 impostorCamera = -transpose(mat3(viewMatrix)) * viewMatrix[3].xyz;
    vec3 toCamera = vec3(impostorCamera.x - impostorRoot.x, 0.0, impostorCamera.z - impostorRoot.z);
    vec3 facing = dot(toCamera, toCamera) > 1e-6 ? normalize(toCamera) : vec3(0.0, 0.0, 1.0);
    vec3 impostorRight = vec3(facing.z, 0.0, -facing.x);
    float side = uImpostorFrame.x * impostorScale;
    worldPos = vec4(impostorRoot + impostorRight * (aPos.x * side) + vec3(0.0, uImpostorFrame.y * impostorScale + aPos.y * side, 0.0), 1.0);
    // Direction to the camera in the instance's frame: view i was baked from angle i / VIEWS turns (from +Z to +X)
    fImpostorX = normalize(vec3(instance[0].x, 0.0, instance[0].z));
    fImpostorZ = vec3(-fImpostorX.z, 0.0, fImpostorX.x);
    float turns = fract(atan(dot(facing, fImpostorX), dot(facing, fImpostorZ)) / 6.2831853);
    float views = uImpostorFrame.z;
    float view = turns * views;
    float view0 = floor(view);
    fImpostorBlend = view - view0;
    float view1 = mod(view0 + 1.0, views);
    // Atlas: views across, albedo on the top half (v 0..0.5, image rows top-down), normals on the bottom half
    vec2 inTile = vec2(aPos.x + 0.5, (1.0 - aPos.y) * 0.5);
#endif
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
#ifdef WIND
    // TREE models carry wind weights in their vertex colours (REN-29 §5.2), not a tint: without this, bark is black
    if (uWindProfile == 2) fColor = vec4(1.0);
#endif
#ifdef IMPOSTOR
    fTexCoords = vec2((view0 + inTile.x) / views, inTile.y);
    fTexCoords1 = vec2((view1 + inTile.x) / views, inTile.y);
    fColor = vec4(1.0);
#endif

    // --- Normal Mapping (TBN Matrix) ---
    // Transform tangent and normal into world space to create the TBN basis.
    // This allows us to perform lighting in world space using normal map details.
    vec3 T = normalize(vec3(modelMatrix() * skinMatrix * vec4(aTangent, 0.0)));
    vec3 N = normalize(vec3(modelMatrix() * skinMatrix * vec4(aNormal, 0.0)));
    T = normalize(T - dot(T, N) * N); // Re-orthogonalize T with respect to N
#ifdef IMPOSTOR
    // The quad's own normal faces the camera (shadow normal offset); lighting reads the atlas normals
    N = facing;
    T = impostorRight;
#endif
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
uniform float u_Transmission; // glass with BLEND: light passing through where it is not reflected

#ifdef INSTANCED
in float fInstanceTint; // -1..1 per instance (REN-29 §3.2 tintVariation)
in float fLodFade;      // LOD cross-fade: 1 drawn; f in 0..1 fading in; -1 - f fading out (the complementary pixels)
uniform float uFoliageTint;
#ifdef IMPOSTOR
in float fImpostorBlend;
in vec3 fImpostorX;
in vec3 fImpostorZ;
#endif
#endif

// --- Scene lighting: sun, lights, shadows, IBL, fog (lighting.glsl includes fog.glsl) ---
#include "fog.glsl"
#include "lighting.glsl"
#include "srgb.glsl"
#ifdef TRAILS
#include "trails.glsl"
uniform int uTrailFast; // 1: three reads of the field instead of five

// Like trailSample, with the slope taken over one texel
float trailSampleFast(vec2 xz, out vec2 grad)
{
    grad = vec2(0.0);
    vec2 local = xz - uTrailWindow.xy;
    float edge = min(min(local.x, local.y), min(uTrailWindow.z - local.x, uTrailWindow.z - local.y));
    if (edge <= 2.0 * TRAIL_TEXEL) return 0.0;
    float fade = smoothstep(2.0 * TRAIL_TEXEL, TRAIL_EDGE_FADE, edge);
    float depth = trailDepthAt(xz);
    grad = (vec2(trailDepthAt(xz + vec2(TRAIL_TEXEL, 0.0)), trailDepthAt(xz + vec2(0.0, TRAIL_TEXEL))) - depth) / TRAIL_TEXEL * fade;
    return depth * fade;
}

// The look of terrain's trails. The field is seen from above, so a trail fades out where the ground is steeper than
// about 63 degrees instead of smearing down a wall.
void applyTrails(vec3 geomN, inout vec3 N, inout vec3 albedo, inout float roughness, inout float ao)
{
    float up = smoothstep(0.29, 0.45, geomN.y);
    if (up <= 0.0 || uTrailWindow.z <= 0.0) return;
    vec2 g;
    float trail = (uTrailFast == 1 ? trailSampleFast(fWorldPos.xz, g) : trailSample(fWorldPos.xz, g)) * up;
    if (trail <= 0.0 && dot(g, g) <= 0.0) return;
    g = clamp(g, vec2(-3.0), vec2(3.0)) * up;
    // The surface is y = height(x, z) - depth: its normal tilts by the slope of the depth, less on steep ground
    N = normalize(N + geomN.y * vec3(g.x, 0.0, g.y));
    float t = smoothstep(0.0, 0.03, trail);
    albedo *= mix(1.0, 0.72, t);
    roughness = clamp(roughness * mix(1.0, 0.8, t), 0.04, 1.0);
    ao *= 1.0 - 0.35 * smoothstep(0.0, 0.08, trail);
}
#endif

// --- Feature Toggles ---
uniform bool uHasBaseColorTexture;
uniform bool u_HasNormalMap;
uniform bool u_HasMetallicRoughnessTexture;
uniform bool u_HasAOTexture;
uniform bool u_HasEmissiveTexture;
// Colour textures hold sRGB: decoded here unless their format is sRGB, which the GPU already decodes (MaterialBinder)
uniform bool u_BaseColorTextureSrgb;
uniform bool u_EmissiveTextureSrgb;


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
#ifdef IMPOSTOR
    baseColorSample = mix(baseColorSample, texture(u_BaseColorTexture, fTexCoords1), fImpostorBlend);
#endif
    if (!u_BaseColorTextureSrgb) baseColorSample.rgb = srgbToLinear(baseColorSample.rgb);
    // uBaseColor arrives linear (MaterialBinder); vertex colours are linear, as in glTF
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
    albedo.rgb = mix(albedo.rgb, srgbToLinear(uSurfaceTint.rgb), uSurfaceTint.a);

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
#ifdef IMPOSTOR
    vec3 impostorN = mix(texture(u_BaseColorTexture, fTexCoords + vec2(0.0, 0.5)).rgb,
                         texture(u_BaseColorTexture, fTexCoords1 + vec2(0.0, 0.5)).rgb, fImpostorBlend) * 2.0 - 1.0;
    N = normalize(impostorN.x * fImpostorX + vec3(0.0, impostorN.y, 0.0) + impostorN.z * fImpostorZ);
#endif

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
        vec3 emissiveSample = texture(u_EmissiveTexture, fTexCoords).rgb;
        emissive *= u_EmissiveTextureSrgb ? emissiveSample : srgbToLinear(emissiveSample);
    }

#ifdef TRAILS
    applyTrails(geomN, N, albedo.rgb, roughness, ao);
#endif

    // 4. Cook-Torrance BRDF calculation
    vec3 F0 = vec3(0.04); 
    F0 = mix(F0, albedo.rgb, metallic);

    bool glass = u_AlphaMode == 2 && u_Transmission > 0.0;
    // Glass scatters only the light it does not let through; reflections (the specular terms) stay whole
    vec3 diffuseAlbedo = glass ? albedo.rgb * (1.0 - u_Transmission) : albedo.rgb;

    vec3 Lo = vec3(0.0);
    
    // --- Sun Light Pass ---
    Lo += sunLighting(fWorldPos, fViewDepth, N, V, geomN, F0, diffuseAlbedo, roughness, metallic);

    // --- Point and Spot Lights Pass ---
    Lo += localLighting(fWorldPos, N, V, geomN, F0, diffuseAlbedo, roughness, metallic);

    // 5. Ambient & Final Composition
    vec3 ambient = ambientLighting(N, V, F0, diffuseAlbedo, roughness, metallic, ao);
    vec3 colorOut = ambient + Lo + emissive;

    // 6. Exposure, tone curve and gamma (tone.glsl)
    colorOut = toneMap(colorOut);

    if (glass) {
        // The blend is src * a + dst * (1 - a): what shows through is (1 - a), so a is what glass does not transmit
        // (more at grazing angles, Fresnel), and the colour is divided by a to add the reflection at full strength.
        // A highlight brighter than a can carry raises a instead, hiding a little of what is behind it.
        float reflected = fresnelSchlickRoughness(max(dot(N, V), 0.0), F0, roughness).g;
        alpha = 1.0 - clamp(u_Transmission, 0.0, 1.0) * (1.0 - reflected);
        alpha = clamp(max(alpha, max(colorOut.r, max(colorOut.g, colorOut.b))), 1e-3, 1.0);
        colorOut /= alpha;
    }

    vec4 finalColor = vec4(colorOut, alpha);

    // 7. Atmospheric fog (fog.glsl), per fragment so large floor triangles fog correctly
    color = vec4(applyFog(finalColor.rgb, uCameraPos, fWorldPos), finalColor.a);
}

    