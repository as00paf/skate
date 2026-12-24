// @skate-contract 1
#type vertex
#version 330 core
layout (location=0) in vec2 aPos;
layout (location=1) in vec4 aColor;
layout (location=2) in vec2 aTexCoords;
// Must match the attribute indices set by RenderBatch2D and UiBatchRenderer (3 and 4)
layout (location = 3) in float aTexId;
layout (location = 4) in float aEntityId;

uniform mat4 uProjection;
uniform mat4 uView;

out vec4 fColor;
out vec2 fTexCoords;
flat out float fTexId;
flat out float fEntityId;

void main()
{
    fColor = aColor;
    fTexCoords = aTexCoords;
    fTexId = aTexId;
    fEntityId = aEntityId;

    gl_Position = uProjection * uView * vec4(aPos, 0.0, 1.0);
}

#type fragment
#version 330 core

in vec4 fColor;
in vec2 fTexCoords;
flat in float fTexId;
flat in float fEntityId;

uniform sampler2D uTextures[8];

out vec4 color;

void main()
{
    // fTexId == -1.0 indicates no texture; valid slots are 0..(N-1)
    if (fTexId >= 0.0) {
        int id = int(fTexId + 0.5);
        vec4 texel = texture(uTextures[id], fTexCoords);
        // World sprites carry encoded entity ids (>= 1) and UI quads 0; only the negative SDF marker selects this path
        if (fEntityId < -0.5) {
            // SDF glyph: the marker holds the distance drawn as the edge, 0.5 on the letter's own outline and less for
            // a grown letter; antialias over one screen pixel, never down to the empty part of the cell
            float edge = -1.5 - fEntityId;
            float w = min(max(fwidth(texel.a) * 0.75, 0.0001), edge);
            color = vec4(fColor.rgb, fColor.a * smoothstep(edge - w, edge + w, texel.a));
        } else {
            color = fColor * texel;
        }
    } else {
        color = fColor;
    }
}