package com.pafoid.skate.engine.render.shader

/**
 * [PBR_MATERIAL] renders like the default mesh shader until changed, within the GLSL subset the Vulkan backend supports
 * (docs/shaders.md).
 */
object ShaderTemplates {
    val PBR_MATERIAL: String = """
        |// A custom material shader. Assign it in a material's "Shader" field. See docs/shaders.md.
        |#type vertex
        |#version 330 core
        |layout (location=0) in vec3 aPos;
        |layout (location=1) in vec2 aTexCoords;
        |layout (location=2) in vec3 aNormal;
        |layout (location=3) in vec3 aTangent;
        |layout (location=4) in vec4 aColor;
        |
        |out vec2 fTexCoords;
        |out vec3 fWorldPos;
        |out vec3 fNormal;
        |out vec4 fColor;
        |out mat3 fTBN;
        |out float fViewDepth;
        |
        |uniform mat4 transformationMatrix;
        |uniform mat4 projectionMatrix;
        |uniform mat4 viewMatrix;
        |uniform float uTextureScale;
        |
        |void main()
        |{
        |    vec4 worldPos = transformationMatrix * vec4(aPos, 1.0);
        |    vec4 viewPos = viewMatrix * worldPos;
        |    fWorldPos = worldPos.xyz;
        |    fViewDepth = -viewPos.z;
        |    fNormal = normalize(mat3(transformationMatrix) * aNormal);
        |    vec3 T = normalize(mat3(transformationMatrix) * aTangent);
        |    T = normalize(T - dot(T, fNormal) * fNormal);
        |    fTBN = mat3(T, cross(fNormal, T), fNormal);
        |    fTexCoords = aTexCoords * uTextureScale;
        |    fColor = aColor;
        |    gl_Position = projectionMatrix * viewPos;
        |}
        |
        |#type fragment
        |#version 330 core
        |in vec2 fTexCoords;
        |in vec3 fWorldPos;
        |in vec3 fNormal;
        |in vec4 fColor;
        |in mat3 fTBN;
        |in float fViewDepth;
        |
        |// Material (PBR schema)
        |uniform sampler2D u_BaseColorTexture;
        |uniform sampler2D u_NormalMap;
        |uniform sampler2D u_MetallicRoughnessTexture;
        |uniform sampler2D u_AOTexture;
        |uniform sampler2D u_EmissiveTexture;
        |uniform vec4 uBaseColor;
        |uniform float u_BaseColorFactor;
        |uniform float u_MetallicFactor;
        |uniform float u_RoughnessFactor;
        |uniform vec3 u_EmissiveFactor;
        |uniform int u_AlphaMode;
        |uniform float u_AlphaCutoff;
        |uniform float u_Transmission; // glass, with alpha mode blend
        |uniform bool uHasBaseColorTexture;
        |uniform bool u_BaseColorTextureSrgb;  // true when the GPU already decodes the texture (an sRGB format)
        |uniform bool u_HasNormalMap;
        |uniform bool u_HasMetallicRoughnessTexture;
        |uniform bool u_HasAOTexture;
        |uniform bool u_HasEmissiveTexture;
        |uniform bool u_EmissiveTextureSrgb;
        |
        |// Sun, lights, shadows, image-based lighting and fog: the same as the default mesh shader
        |#include "lighting.glsl"
        |#include "srgb.glsl"
        |
        |out vec4 color;
        |
        |void main()
        |{
        |    vec4 albedo = uBaseColor * u_BaseColorFactor * fColor;
        |    // uBaseColor arrives linear; colour textures hold sRGB
        |    if (uHasBaseColorTexture) {
        |        vec4 s = texture(u_BaseColorTexture, fTexCoords);
        |        albedo *= vec4(u_BaseColorTextureSrgb ? s.rgb : srgbToLinear(s.rgb), s.a);
        |    }
        |    if (u_AlphaMode == 1 && albedo.a < u_AlphaCutoff) discard;
        |
        |    vec3 geomN = normalize(fNormal);        // shadows and light cut-off use the surface, not the normal map
        |    vec3 N = u_HasNormalMap ? normalize(fTBN * normalize(texture(u_NormalMap, fTexCoords).rgb * 2.0 - 1.0)) : geomN;
        |    vec3 V = normalize(uCameraPos - fWorldPos);
        |    float metallic = u_MetallicFactor;
        |    float roughness = u_RoughnessFactor;
        |    if (u_HasMetallicRoughnessTexture) {
        |        vec4 mr = texture(u_MetallicRoughnessTexture, fTexCoords);
        |        metallic *= mr.b;
        |        roughness *= mr.g;
        |    }
        |    float ao = u_HasAOTexture ? texture(u_AOTexture, fTexCoords).r : 1.0;
        |    vec3 emissive = u_EmissiveFactor;
        |    if (u_HasEmissiveTexture) {
        |        vec3 s = texture(u_EmissiveTexture, fTexCoords).rgb;
        |        emissive *= u_EmissiveTextureSrgb ? s : srgbToLinear(s);
        |    }
        |    vec3 F0 = mix(vec3(0.04), albedo.rgb, metallic);
        |    bool glass = u_AlphaMode == 2 && u_Transmission > 0.0;
        |    vec3 diffuse = glass ? albedo.rgb * (1.0 - u_Transmission) : albedo.rgb;
        |
        |    vec3 lit = sunLighting(fWorldPos, fViewDepth, N, V, geomN, F0, diffuse, roughness, metallic)
        |        + localLighting(fWorldPos, N, V, geomN, F0, diffuse, roughness, metallic)
        |        + ambientLighting(N, V, F0, diffuse, roughness, metallic, ao)
        |        + emissive;
        |
        |    lit = toneMap(lit);                     // exposure, tone curve and gamma, like the default shader
        |    float alpha = u_AlphaMode == 2 ? albedo.a : 1.0;
        |    if (glass) {                            // opaque only where it reflects; the blend multiplies by alpha
        |        float reflected = fresnelSchlickRoughness(max(dot(N, V), 0.0), F0, roughness).g;
        |        alpha = 1.0 - clamp(u_Transmission, 0.0, 1.0) * (1.0 - reflected);
        |        alpha = clamp(max(alpha, max(lit.r, max(lit.g, lit.b))), 1e-3, 1.0);
        |        lit /= alpha;
        |    }
        |    color = vec4(applyFog(lit, uCameraPos, fWorldPos), alpha);
        |}
        |""".trimMargin()
}
