// @skate-contract 1
// What a fragment has behind it, from the copy of the scene depth a pass takes before it draws into the scene. The copy
// keeps one sample per pixel. With several samples per pixel a solid edge can own that sample while the fragment draws
// another one beside it: the copy then holds something in front of the fragment, and a neighbour shows what is behind.

// xy: pixels from here to where the scene behind the fragment shows; z: its depth, moved along the fragment's own plane
// to this pixel's centre; 1: nothing is there, 2: no neighbour shows it. With one sample per pixel always the own depth.
// sampleAt: where in the pixel the copied depth was sampled, from the centre; 0 for a fragment that faces the camera
vec3 sceneBehind(sampler2D depths, vec2 sampleAt)
{
    float own = gl_FragCoord.z;
    vec2 slope = vec2(dFdx(own), dFdy(own));
    ivec2 last = textureSize(depths, 0) - 1;
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    vec3 behind = vec3(0.0, 0.0, texelFetch(depths, min(pixel, last), 0).r);
    if (behind.z < 1.0) behind.z -= dot(slope, sampleAt);
    if (behind.z > own) return behind;
    behind.z = 2.0;
    for (int i = 0; i < 4; ++i) {
        int side = (i / 2) * 2 - 1;
        ivec2 offset = i % 2 == 0 ? ivec2(side, 0) : ivec2(0, side);
        float depth = texelFetch(depths, clamp(pixel + offset, ivec2(0), last), 0).r;
        if (depth < 1.0) depth -= dot(slope, vec2(offset) + sampleAt);
        if (depth > own && depth < behind.z) behind = vec3(vec2(offset), depth);
    }
    return behind;
}
