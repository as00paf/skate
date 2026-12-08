#type vertex
#version 330 core
layout (location = 0) in vec2 aPos;

out vec2 fUv;

// Full-screen quad over the composite target: texel (x, y) is base UV ((x + 0.5) / w, (y + 0.5) / h)
void main() {
    fUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}

#type fragment
#version 330 core
in vec2 fUv;
out vec4 color;

uniform sampler2D uTexture;
uniform vec3 uRowU;     // base UV -> layer UV, first row (u = dot(uRowU, vec3(uv, 1)))
uniform vec3 uRowV;     // second row
uniform float uOpacity;
uniform int uClip;      // 1: a layer, nothing outside its [0, 1] square; 0: the base copy

// REN-32 (GPL-24 §6.4): bakes tattoo layers over a base colour texture, one draw per layer (TextureCompositor)
void main() {
    vec3 p = vec3(fUv, 1.0);
    vec2 uv = vec2(dot(uRowU, p), dot(uRowV, p));
    if (uClip == 1 && (uv.x < 0.0 || uv.y < 0.0 || uv.x > 1.0 || uv.y > 1.0)) discard;
    vec4 c = texture(uTexture, uv);
    color = vec4(c.rgb, c.a * uOpacity);
}
