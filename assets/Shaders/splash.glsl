#type vertex
#version 330 core
layout (location = 0) in vec3 aPos;
layout (location = 1) in vec2 aTexCoords;

out vec2 fTexCoords;

void main() {
    fTexCoords = aTexCoords;
    gl_Position = vec4(aPos, 1.0);
}

#type fragment
#version 330 core
in vec2 fTexCoords;
out vec4 color;

uniform sampler2D uTexture;
uniform float uProgress;
uniform float uAlpha;
// The part of the screen the image covers, aspect kept; black around it
uniform vec2 uImageScale;
// The GPU decodes an sRGB-format image to linear: encode it back, the frame holds display values here
uniform bool uImageSrgb;

#include "srgb.glsl"

void main() {
    // Screen coordinates, origin bottom-left; image rows are stored top first
    vec2 imageUv = (fTexCoords - 0.5) / uImageScale + 0.5;
    vec4 finalColor = vec4(0.0, 0.0, 0.0, 1.0);
    if (all(greaterThanEqual(imageUv, vec2(0.0))) && all(lessThanEqual(imageUv, vec2(1.0)))) {
        vec4 texColor = texture(uTexture, vec2(imageUv.x, 1.0 - imageUv.y));
        if (uImageSrgb) texColor.rgb = linearToSrgb(texColor.rgb);
        finalColor = vec4(mix(finalColor.rgb, texColor.rgb, texColor.a), 1.0);
    }

    // Progress bar along the bottom of the screen
    float barHeight = 0.01;
    if (fTexCoords.y < barHeight) {
        finalColor = fTexCoords.x < uProgress ? vec4(0.8, 0.2, 0.2, 1.0) : vec4(0.2, 0.2, 0.2, 1.0);
    }
    color = vec4(finalColor.rgb, finalColor.a * uAlpha);
}
