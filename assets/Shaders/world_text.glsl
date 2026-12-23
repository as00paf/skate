#type vertex
#version 330 core
layout (location = 0) in vec3 aPos;
layout (location = 1) in vec2 aTexCoords;
layout (location = 2) in vec4 aColor;
layout (location = 3) in float aOutline;
layout (location = 4) in float aEntityId;

uniform mat4 uProjection;
uniform mat4 uView;

#ifdef PICKING
flat out float fEntityId;
#else
out vec2 fTexCoords;
out vec3 fWorldPos;
out vec4 fColor;
flat out float fOutline;
#endif

void main()
{
#ifdef PICKING
    fEntityId = aEntityId;
#else
    fTexCoords = aTexCoords;
    fWorldPos = aPos;
    fColor = aColor;
    fOutline = aOutline;
#endif
    gl_Position = uProjection * uView * vec4(aPos, 1.0);
}

#type fragment
#version 330 core

out vec4 color;

#ifdef PICKING
flat in float fEntityId;

#include "picking_id.glsl"

void main()
{
    color = encodePickId(fEntityId);
}
#else
in vec2 fTexCoords;
in vec3 fWorldPos;
in vec4 fColor;
flat in float fOutline;

uniform sampler2D uTexture;
uniform vec3 uCameraPos;

#include "srgb.glsl"
#include "tone.glsl"
#include "fog.glsl"

// Atlas distances: 0.5 on the glyph's outline, 0 a whole spread outside it
const float GLYPH_EDGE = 0.5;
const float OUTLINE_EDGE = 0.3;

// Fainter pixels are dropped so the empty part of a glyph's quad writes no depth
const float MIN_COVERAGE = 0.1;

// A blur wider than the edge would leave a haze over the whole quad of a tiny glyph
float coverage(float dist, float edge, float blur)
{
    float b = min(blur, edge);
    return smoothstep(edge - b, edge + b, dist);
}

void main()
{
    float dist = texture(uTexture, fTexCoords).r;
    float blur = max(fwidth(dist) * 0.75, 0.0001);
    float fill = coverage(dist, GLYPH_EDGE, blur);
    float covered = fill + (1.0 - fill) * coverage(dist, OUTLINE_EDGE, blur) * fOutline;
    if (covered < MIN_COVERAGE) discard;

    // The outline is black, so mixing it in only scales the text colour
    vec3 text = toneMap(srgbToLinear(fColor.rgb)) * (fill / covered);
    color = vec4(applyFog(text, uCameraPos, fWorldPos), fColor.a * covered);
}
#endif
