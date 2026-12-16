// @skate-contract 2
// ----------------------------------------------------------------------------
// Terrain chunks (REN-28 §4): a shared grid (sample column, row, skirt flag) plus a per-chunk stream (height, normal
// x, normal z, dominant biome). Lit with lighting.glsl like meshes. Variants: PICKING writes the entity id, DEPTH_ONLY
// is the shadow caster. Materials (REN-28 task 5): 8 splat weights per sample from the chunk's SplatAtlas layer,
// reduced to the 4 strongest per pixel (TerrainWeights.topFour), height-blended, triplanar on steep slopes for the
// layers that ask for it, and a far tiling blend against repetition. Chunks without splat shade by height and slope.
// ----------------------------------------------------------------------------

#type vertex
#version 330 core
layout (location=0) in vec3 aGrid;   // i, j, skirt (1 on skirt copies)
layout (location=1) in vec4 aStream; // height (m, terrain-local), normal x, normal z, dominant biome

uniform vec3 uTerrainCorner; // world position of the chunk's (0, 0) sample at height 0
uniform float uTerrainSpacing;
uniform float uSkirtDrop;
#ifdef DEPTH_ONLY
uniform mat4 uLightSpaceMatrix;
#else
uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
#endif

out vec3 fWorldPos;
out vec3 fNormal;
out float fViewDepth;
out vec2 fGrid;
out float fBiome;

#if !defined(DEPTH_ONLY) && !defined(PICKING)
// Trail depth as real geometry (REN-44 §4.3, REN-63): LOD 0 chunks sink their 1 m vertices, the trail patch (0.25 m
// grid under the camera, deep surfaces) sinks its own. Physics keeps the undeformed heightfield.
uniform sampler2D uTrailField;
uniform vec4 uTrailWindow;   // min x, min z, side in metres (0: no field), max depth in metres
uniform int uTrailDisplace;  // 1: this draw's vertices sink by the trail depth
uniform int uTrailPatchMode; // 1: drawing the trail patch
uniform vec4 uTrailPatch;    // patch rect in world metres: min x, min z, max x, max z
const float PATCH_BORDER_BLEND = 1.0; // TrailPatchMesh.BORDER_BLEND

// Same depth and window-edge fade as the fragment's trailSample, without the gradient
float trailDepthVertex(vec2 xz)
{
    if (uTrailWindow.z <= 0.0) return 0.0;
    vec2 local = xz - uTrailWindow.xy;
    float edge = min(min(local.x, local.y), min(uTrailWindow.z - local.x, uTrailWindow.z - local.y));
    if (edge <= 0.1) return 0.0;
    return textureLod(uTrailField, xz / uTrailWindow.z, 0.0).r * uTrailWindow.w * smoothstep(0.1, 2.0, edge);
}

float trailSink(vec3 world)
{
    if (uTrailDisplace != 1 || aGrid.z > 0.5) return 0.0;
    float fine = trailDepthVertex(world.xz);
    if (uTrailPatchMode != 1) return fine;
    // Near its border the patch follows the 1 m chunk's displaced triangle, so it meets the chunks around it
    vec2 c = floor(aGrid.xy);
    vec2 f = aGrid.xy - c;
    vec2 p = uTerrainCorner.xz + c * uTerrainSpacing;
    float d00 = trailDepthVertex(p);
    float d11 = trailDepthVertex(p + vec2(uTerrainSpacing));
    float coarse;
    if (f.x >= f.y) {
        float d10 = trailDepthVertex(p + vec2(uTerrainSpacing, 0.0));
        coarse = d00 + (d10 - d00) * f.x + (d11 - d10) * f.y;
    } else {
        float d01 = trailDepthVertex(p + vec2(0.0, uTerrainSpacing));
        coarse = d00 + (d01 - d00) * f.y + (d11 - d01) * f.x;
    }
    float edge = min(min(world.x - uTrailPatch.x, world.z - uTrailPatch.y), min(uTrailPatch.z - world.x, uTrailPatch.w - world.z));
    return mix(coarse, fine, smoothstep(0.0, PATCH_BORDER_BLEND, edge));
}
#endif

void main()
{
    fGrid = aGrid.xy;
    fBiome = aStream.w;
    vec3 world = uTerrainCorner + vec3(aGrid.x * uTerrainSpacing, aStream.x - aGrid.z * uSkirtDrop, aGrid.y * uTerrainSpacing);
#if !defined(DEPTH_ONLY) && !defined(PICKING)
    world.y -= trailSink(world);
#endif
    fWorldPos = world;
    fNormal = vec3(aStream.y, sqrt(max(1.0 - aStream.y * aStream.y - aStream.z * aStream.z, 0.0)), aStream.z);
#ifdef DEPTH_ONLY
    fViewDepth = 0.0;
    gl_Position = uLightSpaceMatrix * vec4(world, 1.0);
#else
    vec4 view = viewMatrix * vec4(world, 1.0);
    fViewDepth = -view.z;
    gl_Position = projectionMatrix * view;
#endif
}

#type fragment
#version 330 core

in vec3 fWorldPos;
in vec3 fNormal;
in float fViewDepth;
in vec2 fGrid;
in float fBiome;

#if defined(DEPTH_ONLY)

void main() {}

#elif defined(PICKING)

#include "picking_id.glsl"
uniform float uEntityId;
out vec4 color;
void main() { color = encodePickId(uEntityId); }

#else

out vec4 color;
uniform float uSelected; // 1 selected, 2 hovered (SelectionHighlight)
uniform float uTerrainBase; // world height of the terrain's origin

#include "lighting.glsl"
#include "srgb.glsl"

// Materials
uniform int uSplatLayer;          // chunk's SplatAtlas layer, -1: no weights (height/slope fallback)
uniform float uChunkQuads;
uniform sampler2DArray uSplat0;   // weights of layers 0-3
uniform sampler2DArray uSplat1;   // weights of layers 4-7
uniform sampler2DArray uLayerAlbedo; // rgb albedo, a = height
uniform sampler2DArray uLayerNormal;
uniform sampler2DArray uLayerOrm;    // occlusion, roughness, metallic
uniform vec4 uLayerTilingA;
uniform vec4 uLayerTilingB;
uniform vec4 uLayerTriplanarA;
uniform vec4 uLayerTriplanarB;
uniform int uBiomeDebug;
uniform int uFarTile;       // REN-28 §15.4: 1 far-field tile with macro colour, 2 far tile without it yet, 0 detail
uniform sampler2D uMacro;   // macro colour map of the whole terrain
uniform vec3 uMacroArea;    // (min x, min z, size) in world metres
uniform vec3 uBiomeColor0;
uniform vec3 uBiomeColor1;
uniform vec3 uBiomeColor2;
uniform vec3 uBiomeColor3;
uniform vec3 uBiomeColor4;
uniform vec3 uBiomeColor5;
uniform vec3 uBiomeColor6;
uniform vec3 uBiomeColor7;
// Surface debug view (REN-60): tint by the surface of the dominant layer, one colour per layer
uniform int uSurfaceDebug;
uniform vec3 uSurfaceColor0;
uniform vec3 uSurfaceColor1;
uniform vec3 uSurfaceColor2;
uniform vec3 uSurfaceColor3;
uniform vec3 uSurfaceColor4;
uniform vec3 uSurfaceColor5;
uniform vec3 uSurfaceColor6;
uniform vec3 uSurfaceColor7;
// Trails (REN-61, REN-44 §4.3): depth around the camera, repeating (toroidal); shading only (normal, parallax, darkening)
uniform sampler2D uTrailField;
uniform vec4 uTrailWindow;  // min x, min z, side in metres (0: no field), max depth in metres
uniform int uTrailPatchMode; // 1: drawing the trail patch (real depth: no parallax)
uniform vec4 uTrailPatch;    // patch rect (world min x, min z, max x, max z): chunk fragments under it are the patch's
uniform vec4 uSnowCover;      // REN-65: cover 0..1, terrain height scale (m), snow layer (-1: plain snow), unused
const float TRAIL_TEXEL = 0.05;
const float TRAIL_EDGE_FADE = 2.0; // metres: trails fade out at the field's edge instead of ending in a seam

// World position the layer maps are sampled at: the fragment, shifted by trail parallax
vec3 gUvPos;

const float TRIPLANAR_SLOPE = 0.35;   // 1 - N.y above which triplanar layers project on X and Z
const float HEIGHT_BLEND_DEPTH = 0.2;
const float FAR_TILING_START = 30.0;  // metres
const float FAR_TILING_END = 120.0;

float layerParam(vec4 a, vec4 b, int i) { return i < 4 ? a[i] : b[i - 4]; }

vec3 biomeColor(int b)
{
    if (b == 0) return uBiomeColor0; if (b == 1) return uBiomeColor1; if (b == 2) return uBiomeColor2;
    if (b == 3) return uBiomeColor3; if (b == 4) return uBiomeColor4; if (b == 5) return uBiomeColor5;
    if (b == 6) return uBiomeColor6; return uBiomeColor7;
}

vec3 surfaceColor(int l)
{
    if (l == 0) return uSurfaceColor0; if (l == 1) return uSurfaceColor1; if (l == 2) return uSurfaceColor2;
    if (l == 3) return uSurfaceColor3; if (l == 4) return uSurfaceColor4; if (l == 5) return uSurfaceColor5;
    if (l == 6) return uSurfaceColor6; return uSurfaceColor7;
}

// One map of one layer at this fragment: planar (XZ) or triplanar, blended with an 8x coarser tiling far away
vec4 layerSample(sampler2DArray tex, int layer, vec3 n, float farMix)
{
    float tiling = layerParam(uLayerTilingA, uLayerTilingB, layer);
    bool tri = layerParam(uLayerTriplanarA, uLayerTriplanarB, layer) > 0.5 && (1.0 - n.y) > TRIPLANAR_SLOPE;
    vec3 p = gUvPos / tiling;
    if (!tri) {
        vec4 near = texture(tex, vec3(p.xz, float(layer)));
        vec4 far = texture(tex, vec3(p.xz * 0.125, float(layer)));
        return mix(near, far, farMix);
    }
    vec3 w = pow(abs(n), vec3(4.0));
    w /= (w.x + w.y + w.z);
    return texture(tex, vec3(p.zy, float(layer))) * w.x + texture(tex, vec3(p.xz, float(layer))) * w.y + texture(tex, vec3(p.xy, float(layer))) * w.z;
}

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

// Global snow cover (REN-65): mirrors SnowCover.weight. High, flat ground first; the snow line comes down with the cover
const float SNOW_BAND = 0.1;
const float SNOW_SLOPE_MIN = 25.0;
const float SNOW_SLOPE_RANGE = 20.0;
const float SNOW_SLOPE_FADE = 8.0;
const float SNOW_RAMP = 4.0;
const vec3 SNOW_ALBEDO = vec3(0.9, 0.92, 0.95);
const float SNOW_ROUGHNESS = 0.6;

float snowWeight(float localHeight, float normalY)
{
    if (!(uSnowCover.x > 0.0)) return 0.0;
    float c = min(uSnowCover.x, 1.0);
    float scale = max(uSnowCover.y, 1.0);
    float line = (1.0 - c) * scale;
    float high = smoothstep(line - SNOW_BAND * scale, line, localHeight);
    float maxSlope = radians(SNOW_SLOPE_MIN + SNOW_SLOPE_RANGE * c);
    float flatness = smoothstep(cos(maxSlope + radians(SNOW_SLOPE_FADE)), cos(maxSlope), normalY);
    return high * flatness * min(1.0, c * SNOW_RAMP);
}

// Placeholder by height and slope when the chunk has no splat weights
vec3 fallbackAlbedo(vec3 n, float y)
{
    vec3 albedo = mix(vec3(0.76, 0.70, 0.50), vec3(0.30, 0.45, 0.18), smoothstep(0.5, 2.0, y - uTerrainBase));
    return mix(albedo, vec3(0.42, 0.40, 0.38), smoothstep(0.75, 0.6, n.y));
}

void main()
{
    // Under the trail patch the patch draws the ground (REN-63)
    if (uTrailPatchMode == 0 && uFarTile == 0 && fWorldPos.x > uTrailPatch.x && fWorldPos.x < uTrailPatch.z
        && fWorldPos.z > uTrailPatch.y && fWorldPos.z < uTrailPatch.w) discard;
    vec3 geomN = normalize(fNormal);
    vec3 V = normalize(uCameraPos - fWorldPos);
    vec3 albedo;
    vec3 N = geomN;
    float roughness = 0.9;
    float metallic = 0.0;
    float ao = 1.0;
    int dominant = -1;

    // Trails: the visible floor of a track lies deeper along the view ray (parallax of the layer maps)
    vec2 trailGrad = vec2(0.0);
    float trail = uFarTile == 0 ? trailSample(fWorldPos.xz, trailGrad) : 0.0;
    gUvPos = fWorldPos;
    if (trail > 0.0 && uTrailPatchMode == 0) gUvPos.xz -= V.xz / max(V.y, 0.25) * trail;

    if (uFarTile == 1) {
        albedo = texture(uMacro, (fWorldPos.xz - uMacroArea.xy) / uMacroArea.z).rgb;
    } else if (uSplatLayer >= 0) {
        vec3 suv = vec3((fGrid + 0.5) / (uChunkQuads + 1.0), float(uSplatLayer));
        vec4 wa = texture(uSplat0, suv);
        vec4 wb = texture(uSplat1, suv);
        float all8[8] = float[8](wa.x, wa.y, wa.z, wa.w, wb.x, wb.y, wb.z, wb.w);
        // The 4 strongest layers (TerrainWeights.topFour)
        int ids[4];
        float ws[4];
        for (int k = 0; k < 4; ++k) {
            int best = 0;
            for (int i = 1; i < 8; ++i) if (all8[i] > all8[best]) best = i;
            ids[k] = best; ws[k] = all8[best]; all8[best] = -1.0;
        }
        dominant = ids[0];
        float farMix = smoothstep(FAR_TILING_START, FAR_TILING_END, fViewDepth);
        vec4 alb[4];
        float heights[4];
        float top = -1e9;
        for (int k = 0; k < 4; ++k) {
            alb[k] = layerSample(uLayerAlbedo, ids[k], geomN, farMix);
            heights[k] = alb[k].a + ws[k];
            top = max(top, heights[k]);
        }
        // Height blend: stones poke through sand instead of a flat cross-fade
        float bw[4];
        float total = 0.0;
        for (int k = 0; k < 4; ++k) { bw[k] = ws[k] > 0.0 ? max(heights[k] - (top - HEIGHT_BLEND_DEPTH), 0.0) : 0.0; total += bw[k]; }
        albedo = vec3(0.0);
        vec3 nts = vec3(0.0);
        vec3 orm = vec3(0.0);
        for (int k = 0; k < 4; ++k) {
            float w = bw[k] / max(total, 1e-5);
            if (w <= 0.0) continue;
            albedo += alb[k].rgb * w;
            nts += (layerSample(uLayerNormal, ids[k], geomN, farMix).xyz * 2.0 - 1.0) * w;
            orm += layerSample(uLayerOrm, ids[k], geomN, farMix).xyz * w;
        }
        // Planar tangent frame: u along +X, v along +Z
        vec3 T = normalize(vec3(1.0, 0.0, 0.0) - geomN * geomN.x);
        vec3 B = cross(T, geomN);
        N = normalize(T * nts.x + B * nts.y + geomN * max(nts.z, 0.2));
        ao = orm.r;
        roughness = clamp(orm.g, 0.04, 1.0);
        metallic = orm.b;
    } else {
        albedo = fallbackAlbedo(geomN, fWorldPos.y);
        dominant = 0;
    }
    // Snow cover over the layers: the terrain's snow layer near, plain snow far and without one
    float snow = snowWeight(fWorldPos.y - uTerrainBase, geomN.y);
    if (snow > 0.0) {
        int snowLayer = int(floor(uSnowCover.z + 0.5));
        vec3 snowAlbedo = SNOW_ALBEDO;
        if (snowLayer >= 0 && uFarTile == 0 && uSplatLayer >= 0) {
            snowAlbedo = layerSample(uLayerAlbedo, snowLayer, geomN, smoothstep(FAR_TILING_START, FAR_TILING_END, fViewDepth)).rgb;
        }
        albedo = mix(albedo, snowAlbedo, snow);
        N = normalize(mix(N, geomN, snow));
        roughness = mix(roughness, SNOW_ROUGHNESS, snow);
        metallic *= 1.0 - snow;
        ao = mix(ao, 1.0, snow);
        if (snow >= 0.5 && snowLayer >= 0) dominant = snowLayer;
    }
    // Layer maps, the macro map and the albedo constants all hold sRGB; light in linear
    albedo = srgbToLinear(albedo);
    if (trail > 0.0 || dot(trailGrad, trailGrad) > 0.0) {
        // Height is -depth: the walls of a track face into it; compacted, damp ground darkens inside
        vec2 g = clamp(trailGrad, vec2(-3.0), vec2(3.0));
        N = normalize(N + vec3(g.x, 0.0, g.y));
        float t = smoothstep(0.0, 0.03, trail);
        albedo *= mix(1.0, 0.72, t);
        roughness = clamp(roughness * mix(1.0, 0.8, t), 0.04, 1.0);
        ao *= 1.0 - 0.35 * smoothstep(0.0, 0.08, trail);
    }
    if (uBiomeDebug == 1) albedo = mix(albedo, srgbToLinear(biomeColor(int(fBiome + 0.5))), 0.75);
    if (uSurfaceDebug == 1 && dominant >= 0) albedo = mix(albedo, srgbToLinear(surfaceColor(dominant)), 0.75);

    vec3 F0 = mix(vec3(0.04), albedo, metallic);
    vec3 lit = sunLighting(fWorldPos, fViewDepth, N, V, geomN, F0, albedo, roughness, metallic)
        + localLighting(fWorldPos, N, V, geomN, F0, albedo, roughness, metallic)
        + ambientLighting(N, V, F0, albedo, roughness, metallic, ao);
    vec3 mapped = toneMap(lit);
    if (uSelected > 0.5) mapped = mix(mapped, vec3(1.0, 0.6, 0.1), uSelected > 1.5 ? 0.12 : 0.25);
    color = vec4(applyFog(mapped, uCameraPos, fWorldPos), 1.0);
}

#endif
