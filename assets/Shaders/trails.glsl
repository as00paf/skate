// @skate-contract 1
// ----------------------------------------------------------------------------
// The trail field, for the fragment stage of terrain and of meshes that take trails: the depth pressed into the
// ground around the camera, seen from above in world x and z and repeating (toroidal). Terrain and meshes each have
// a field of their own under these names. DeformationField fills it.
// ----------------------------------------------------------------------------

uniform sampler2D uTrailField;
uniform vec4 uTrailWindow;  // min x, min z, side in metres (0: no field), max depth in metres
const float TRAIL_TEXEL = 0.05;
const float TRAIL_EDGE_FADE = 2.0; // metres: trails fade out at the field's edge instead of ending in a seam

float trailDepthAt(vec2 xz) { return texture(uTrailField, xz / uTrailWindow.z).r * uTrailWindow.w; }

// Trail depth at xz (m) and its gradient (d depth / dx, d depth / dz), faded towards the window's edge
float trailSample(vec2 xz, out vec2 grad)
{
    grad = vec2(0.0);
    if (uTrailWindow.z <= 0.0) return 0.0;
    vec2 local = xz - uTrailWindow.xy;
    float edge = min(min(local.x, local.y), min(uTrailWindow.z - local.x, uTrailWindow.z - local.y));
    if (edge <= 2.0 * TRAIL_TEXEL) return 0.0;
    float fade = smoothstep(2.0 * TRAIL_TEXEL, TRAIL_EDGE_FADE, edge);
    float l = trailDepthAt(xz - vec2(TRAIL_TEXEL, 0.0));
    float r = trailDepthAt(xz + vec2(TRAIL_TEXEL, 0.0));
    float b = trailDepthAt(xz - vec2(0.0, TRAIL_TEXEL));
    float f = trailDepthAt(xz + vec2(0.0, TRAIL_TEXEL));
    grad = vec2(r - l, f - b) / (2.0 * TRAIL_TEXEL) * fade;
    return trailDepthAt(xz) * fade;
}
