// @skate-contract 1
// sRGB transfer functions (IEC 61966-2-1, the piecewise curve GPUs use for sRGB textures), so a texture decoded here
// matches one the hardware decodes. Mirrors com.pafoid.skate.engine.render.material.Srgb (SrgbTest).
// Colour textures (albedo, emissive) and authored colours hold sRGB; lighting works on linear values.

vec3 srgbToLinear(vec3 c) {
    c = max(c, vec3(0.0));
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(vec3(0.04045), c));
}

vec3 linearToSrgb(vec3 c) {
    c = max(c, vec3(0.0));
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(vec3(0.0031308), c));
}
