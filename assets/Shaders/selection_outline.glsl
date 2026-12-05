// Editor selection outline, step 2 (REN-58): a full-screen pass over the final image. A pixel outside a silhouette of the
// mask (selection_mask.glsl) and within the outline width of it, in pixels, gets the outline colour: the width stays
// constant at any distance and sub-meshes inside the silhouette get no line. Parts hidden behind other geometry draw
// at uOccludedOpacity; the hover outline is thinner and drawn at uHoverOpacity.
#type vertex
#version 330 core
layout (location = 0) in vec3 aPos;
layout (location = 1) in vec2 aTexCoords;

void main() {
    gl_Position = vec4(aPos, 1.0);
}

#type fragment
#version 330 core
out vec4 color;

uniform sampler2D uSelectionMask;
uniform float uOutlineWidth; // selected outline, pixels; 0 = none
uniform float uHoverWidth;   // hovered outline, pixels; 0 = none
uniform vec3 uOutlineColor;
uniform float uHoverOpacity;
uniform float uOccludedOpacity;

const float FAR = 1.0e9;

// Coverage of a pixel at squared distance d2 from the nearest silhouette pixel, anti-aliased over one pixel.
float coverage(float d2, float width) {
    return clamp(width + 0.5 - sqrt(d2), 0.0, 1.0);
}

void main() {
    ivec2 size = textureSize(uSelectionMask, 0);
    ivec2 p = ivec2(gl_FragCoord.xy);
    vec4 here = texelFetch(uSelectionMask, p, 0);
    if (here.r > 0.5) discard; // inside the selected silhouette

    float reach = max(uOutlineWidth, uHoverWidth) + 0.5;
    int r = int(ceil(reach));
    float selected = FAR, selectedVisible = FAR, hovered = FAR, hoveredVisible = FAR;
    for (int y = -r; y <= r; y++) {
        for (int x = -r; x <= r; x++) {
            float d2 = float(x * x + y * y);
            if (d2 > reach * reach) continue;
            vec4 m = texelFetch(uSelectionMask, clamp(p + ivec2(x, y), ivec2(0), size - 1), 0);
            if (m.r > 0.5) selected = min(selected, d2);
            if (m.g > 0.5) selectedVisible = min(selectedVisible, d2);
            if (m.b > 0.5) hovered = min(hovered, d2);
            if (m.a > 0.5) hoveredVisible = min(hoveredVisible, d2);
        }
    }

    float alpha = max(coverage(selectedVisible, uOutlineWidth), uOccludedOpacity * coverage(selected, uOutlineWidth));
    if (here.b < 0.5) {
        float hover = max(coverage(hoveredVisible, uHoverWidth), uOccludedOpacity * coverage(hovered, uHoverWidth));
        alpha = max(alpha, uHoverOpacity * hover);
    }
    if (alpha <= 0.0) discard;
    color = vec4(uOutlineColor, alpha);
}
