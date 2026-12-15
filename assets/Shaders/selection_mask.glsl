// Editor selection outline, step 1 (REN-58): the selected and hovered hierarchies drawn into a mask, without depth test,
// so every sub-mesh adds to one combined silhouette. Channels: R selected, G selected and visible, B hovered, A hovered
// and visible. "Visible" compares the fragment's view distance with the scene depth the geometry pass left.
#type vertex
#version 330 core
layout (location=0) in vec3 aPos;
layout (location=1) in vec2 aTexCoords;
layout (location=6) in ivec4 aJoints;
layout (location=7) in vec4 aWeights;

uniform mat4 transformationMatrix;
uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
uniform float uTextureScale;

#define MAX_BONES 100 // SkeletonComponent.MAX_BONES; GL ES 3.0 caps it (GlslToGles.ES30_LIMITS)
layout(std140) uniform SkinBlock {
    mat4 u_JointMatrices[MAX_BONES];
};
uniform bool u_HasSkin;

out vec2 fTexCoords;

void main()
{
    mat4 skinMatrix = mat4(1.0);
    if (u_HasSkin) {
        skinMatrix =
            aWeights.x * u_JointMatrices[aJoints.x] +
            aWeights.y * u_JointMatrices[aJoints.y] +
            aWeights.z * u_JointMatrices[aJoints.z] +
            aWeights.w * u_JointMatrices[aJoints.w];
    }
    gl_Position = projectionMatrix * viewMatrix * transformationMatrix * skinMatrix * vec4(aPos, 1.0);

    float texScale = uTextureScale > 0.0 ? uTextureScale : 1.0;
    fTexCoords = aTexCoords * texScale;
}

#type fragment
#version 330 core
in vec2 fTexCoords;

uniform sampler2D u_BaseColorTexture;
uniform int u_AlphaMode; // 0: OPAQUE, 1: MASK, 2: BLEND
uniform float u_AlphaCutoff;
uniform bool u_HasBaseColorTexture;

uniform sampler2D uSceneDepth;
uniform mat4 uInverseProjection;
uniform vec2 uInvTargetSize;
uniform float uOutlineHover; // 0: selected, 1: hovered

out vec4 color;

// Distance along the view axis of a [0, 1] depth value; works for perspective and orthographic projections.
float viewDistance(float depth) {
    vec4 v = uInverseProjection * vec4(0.0, 0.0, depth * 2.0 - 1.0, 1.0);
    return -v.z / v.w;
}

void main()
{
    // Cut-outs are not part of the silhouette, as in picking
    if (u_AlphaMode > 0 && u_HasBaseColorTexture && texture(u_BaseColorTexture, fTexCoords).a < u_AlphaCutoff) discard;

    float self = viewDistance(gl_FragCoord.z);
    float scene = viewDistance(texture(uSceneDepth, gl_FragCoord.xy * uInvTargetSize).r);
    // The object drew this depth itself in another program: a small relative tolerance absorbs the difference
    float visible = self <= scene * 1.002 + 0.002 ? 1.0 : 0.0;
    color = uOutlineHover > 0.5 ? vec4(0.0, 0.0, 1.0, visible) : vec4(1.0, visible, 0.0, 0.0);
}
