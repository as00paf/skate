// Shared picking output (REN-94), included by every fragment stage that writes the picking target. The target is
// RGBA8 on every backend, so it needs no float color buffer (GL ES 3.0): the encoded entity id (EntityIdEncoder,
// 0 = nothing) is split into its low, middle and high bytes in R, G and B. PickingTexture.decode reads them back.
// Exact for ids below 2^24, the range a float holds exactly. Only multiplies by powers of two, which are exact, so no
// division rounding moves a byte.

vec4 encodePickId(float id)
{
    // Ids arrive whole (uniforms, flat varyings); + 0.5 would round 2^24 - 1 up to 2^24, a float's next value there
    float v = floor(id + 0.25);
    float high = floor(v * 0.0000152587890625);    // v / 65536
    float rest = v - high * 65536.0;
    float middle = floor(rest * 0.00390625);       // rest / 256
    float low = rest - middle * 256.0;
    return vec4(low, middle, high, 255.0) / 255.0;
}
