// @skate-contract 1
// Scene tone curve, shared by every shader that writes lit scene colour (meshes, terrain, water) and by the IBL
// decode, which inverts it. Mirrors com.pafoid.skate.engine.render.post.ToneCurve; keep the two in sync (ToneCurveTest).
//
// uToneCurve: 0 = ACES fitted (Narkowicz), 1 = Reinhard. uExposureEv: exposure in stops. Both default to 0 when a
// renderer never sets them (thumbnails, previews), which is ACES at exposure 1. The result is gamma 2.2 encoded for
// the LDR scene target.

uniform int uToneCurve;
uniform float uExposureEv;

const float TONE_GAMMA = 2.2;
// Highest linear output the inverse accepts: ACES reaches 1.0 at a finite input, Reinhard never does
const float TONE_MAX_LINEAR = 0.995;

vec3 toneAces(vec3 x) {
    return clamp((x * (2.51 * x + 0.03)) / (x * (2.43 * x + 0.59) + 0.14), 0.0, 1.0);
}

// Positive root of (2.51 - 2.43y)x^2 + (0.03 - 0.59y)x - 0.14y = 0
vec3 toneAcesInverse(vec3 y) {
    vec3 a = 2.51 - 2.43 * y;
    vec3 b = 0.03 - 0.59 * y;
    return (-b + sqrt(b * b + 4.0 * a * 0.14 * y)) / (2.0 * a);
}

vec3 toneMap(vec3 radiance) {
    vec3 x = max(radiance, vec3(0.0)) * exp2(uExposureEv);
    vec3 linear = uToneCurve == 1 ? x / (x + vec3(1.0)) : toneAces(x);
    return pow(linear, vec3(1.0 / TONE_GAMMA));
}

// Display value -> the radiance toneMap maps back to it, capped where the curve flattens
vec3 toneUnmap(vec3 display) {
    vec3 linear = min(pow(clamp(display, 0.0, 1.0), vec3(TONE_GAMMA)), vec3(TONE_MAX_LINEAR));
    vec3 x = uToneCurve == 1 ? linear / (1.0 - linear) : toneAcesInverse(linear);
    return x * exp2(-uExposureEv);
}
