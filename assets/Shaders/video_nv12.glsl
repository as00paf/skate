#type vertex
#version 330 core
layout (location = 0) in vec2 aPos;

void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
}

#type fragment
#version 330 core
// One byte of an NV12 picture: the frame's rows of luma from the top, then half as many rows of Cb and Cr pairs
layout (location = 0) out vec4 plane;

uniform sampler2D uFrame;

const vec3 LUMA = vec3(0.2126, 0.7152, 0.0722);

vec3 pixel(int x, int rowFromTop) {
    ivec2 size = textureSize(uFrame, 0);
    return texelFetch(uFrame, ivec2(clamp(x, 0, size.x - 1), size.y - 1 - rowFromTop), 0).rgb;
}

// H.264 and VP9 place 4:2:0 chroma on the left column of its four pixels, halfway between their rows
vec3 chromaSource(int x, int rowFromTop) {
    vec3 sides = pixel(x - 1, rowFromTop) + pixel(x + 1, rowFromTop)
        + pixel(x - 1, rowFromTop + 1) + pixel(x + 1, rowFromTop + 1);
    return (sides + 2.0 * (pixel(x, rowFromTop) + pixel(x, rowFromTop + 1))) / 8.0;
}

void main() {
    ivec2 at = ivec2(gl_FragCoord.xy);
    int height = textureSize(uFrame, 0).y;
    float code;
    if (at.y < height) {
        code = 16.0 + 219.0 * dot(pixel(at.x, at.y), LUMA);
    } else {
        int column = at.x / 2 * 2;
        vec3 rgb = chromaSource(column, (at.y - height) * 2);
        float luma = dot(rgb, LUMA);
        float difference = at.x == column ? (rgb.b - luma) / 1.8556 : (rgb.r - luma) / 1.5748;
        code = 128.0 + 224.0 * difference;
    }
    plane = vec4(code / 255.0, 0.0, 0.0, 1.0);
}
