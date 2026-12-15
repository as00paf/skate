#type vertex
#version 330 core
layout (location=0) in vec3 aPos;
layout (location=1) in vec2 aTexCoords;
layout (location=6) in ivec4 aJoints;
layout (location=7) in vec4 aWeights;
layout (location = 9) in float aEntityId;
#ifdef WIND
layout (location=4) in vec4 aColor;
#include "wind.glsl"
#endif

uniform mat4 transformationMatrix;
#ifdef INSTANCED
// REN-29 §4.1: world matrix rows from the instance stream (VertexLayouts.INSTANCE_TRANSFORM), plus params
layout (location=10) in vec4 aInstanceRow0;
layout (location=11) in vec4 aInstanceRow1;
layout (location=12) in vec4 aInstanceRow2;
layout (location=13) in vec4 aInstanceParams; // tint, random, wind phase, LOD fade
// A function, not a #define: GlslToVulkan hoists every #define above the #ifdefs
mat4 modelMatrix() { return transpose(mat4(aInstanceRow0, aInstanceRow1, aInstanceRow2, vec4(0.0, 0.0, 0.0, 1.0))); }
// Vegetation (REN-29 §4.2): the same grass density falloff as the colour pass, so thinned-out grass isn't clicked
uniform vec2 uFoliageFade;
#else
mat4 modelMatrix() { return transformationMatrix; }
#endif
uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
uniform float uEntityId;
uniform bool uUseBatchId;
uniform float uTextureScale;

#define MAX_BONES 100 // SkeletonComponent.MAX_BONES; GL ES 3.0 caps it (GlslToGles.ES30_LIMITS)
layout(std140) uniform SkinBlock {
    mat4 u_JointMatrices[MAX_BONES];
};
uniform bool u_HasSkin;

flat out float fEntityId;
out vec2 fTexCoords;

void main()
{
    if (uUseBatchId) {
        fEntityId = aEntityId;
    } else {
        fEntityId = uEntityId;
    }

    mat4 skinMatrix = mat4(1.0);
    if (u_HasSkin) {
        skinMatrix =
            aWeights.x * u_JointMatrices[aJoints.x] +
            aWeights.y * u_JointMatrices[aJoints.y] +
            aWeights.z * u_JointMatrices[aJoints.z] +
            aWeights.w * u_JointMatrices[aJoints.w];
    }

    // Apply skinning then model-to-world transformation
    vec4 worldPos = modelMatrix() * skinMatrix * vec4(aPos, 1.0);
#ifdef WIND
    worldPos.xyz += windDisplacement(worldPos.xyz, modelMatrix()[3].xyz, aPos.y, aColor);
#endif
#ifdef INSTANCED
    if (uFoliageFade.y > 0.0) {
        vec3 cameraPos = -transpose(mat3(viewMatrix)) * viewMatrix[3].xyz;
        vec3 root = modelMatrix()[3].xyz;
        float density = 1.0 - smoothstep(uFoliageFade.x, uFoliageFade.y, distance(root, cameraPos));
        if (aInstanceParams.y >= density) worldPos.xyz = root;
    }
#endif

    // Transform to clip space
    gl_Position = projectionMatrix * viewMatrix * worldPos;

    float texScale = uTextureScale > 0.0 ? uTextureScale : 1.0;
    fTexCoords = aTexCoords * texScale;
}

#type fragment
#version 330 core

flat in float fEntityId;
in vec2 fTexCoords;

uniform sampler2D u_BaseColorTexture;
uniform int u_AlphaMode;// 0: OPAQUE, 1: MASK, 2: BLEND
uniform float u_AlphaCutoff;
uniform bool u_HasBaseColorTexture;

#include "picking_id.glsl"

out vec4 color;

void main()
{
    if (u_AlphaMode > 0 && u_HasBaseColorTexture) {
        vec4 texColor = texture(u_BaseColorTexture, fTexCoords);
        if (texColor.a < u_AlphaCutoff) {
            discard;
        }
    }

    color = encodePickId(fEntityId);
}
