#type vertex
#version 330 core
layout (location = 0) in vec3 aPos;
layout (location = 1) in float aAcross;
layout (location = 2) in float aDarkness;

uniform mat4 uProjection;
uniform mat4 uView;

out vec3 fWorldPos;
out float fAcross;
out float fDarkness;

void main()
{
    fWorldPos = aPos;
    fAcross = aAcross;
    fDarkness = aDarkness;
    gl_Position = uProjection * uView * vec4(aPos, 1.0);
}

#type fragment
#version 330 core

in vec3 fWorldPos;
in float fAcross;
in float fDarkness;

uniform vec3 uCameraPos;

#include "fog.glsl"

out vec4 color;

// Share of the half width over which each side fades out
const float SOFT_SIDE = 0.3;

void main()
{
    float soft = clamp(fwidth(fAcross), SOFT_SIDE, 1.0);
    float side = 1.0 - smoothstep(1.0 - soft, 1.0, abs(fAcross));
    // The blend darkens the lit surface and its fog alike; this colour puts back the fog in front of the mark
    color = vec4(uFogColor * fogAmount(uCameraPos, fWorldPos), fDarkness * side);
}
