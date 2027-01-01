// @skate-contract 2
// ----------------------------------------------------------------------------
// Water surface (REN-29 §6): Gerstner waves on a chunked grid, refraction of the scene copy, Beer-Lambert absorption,
// IBL + screen-space reflections (task 8), shore and crest foam, sun and local light speculars, fog.
// The PICKING variant writes the entity id instead (picking pass).
// The OCEAN variant (REN-29 §6.7) draws the infinite ocean: camera-following clipmap rings in grid units
// (OceanMeshBuilder), geomorphed onto the next ring, waves faded by ring quad size and scaled by shoaling, a flat
// horizon skirt, and fragments discarded over land (OceanMask texture) and inside bounded water that cuts the ocean.
// Uniforms: frame lighting from SceneFrame (lighting.glsl), waves and surface from WaterRenderer, material params
// from the "water" schema (WaterSchema).
// ----------------------------------------------------------------------------

#type vertex
#version 330 core
layout (location=0) in vec3 aPos; // water-local XZ; y = 0 on the surface, -1 on skirt vertices

uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
uniform mat4 uWaterModel;  // translation + yaw of the water entity
uniform float uWaveTime;   // EnvironmentClock time
uniform float uSkirtDepth; // how far skirts hang below the surface

#include "water_waves.glsl"

#ifdef OCEAN
uniform vec4 uOceanRing;      // origin x, origin z, quad size (m), 1 = horizon skirt
uniform vec3 uOceanCamera;    // camera world position (geomorph distance)
uniform float uSeaLevel;
uniform vec2 uOceanSkirt;     // skirt inner and outer half-size (m), around the ring origin
uniform sampler2D uOceanMask; // R8: 0 land, 128..255 sea with the shoaling factor (OceanMask.texels)
uniform vec4 uOceanMaskArea;  // min x, min z, 1 / size x, 1 / size z; z = 0: no mask (sea everywhere)

// Wave amplitude factor from the mask: 1 in deep water and outside the mask, 0 on land. The mask ends where the
// terrain ends, which is not a coast: over its outer cells the factor returns to the open sea's (REN-84).
float oceanShoal(vec2 p)
{
    if (uOceanMaskArea.z <= 0.0) return 1.0;
    vec2 uv = (p - uOceanMaskArea.xy) * uOceanMaskArea.zw;
    if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) return 1.0;
    float v = textureLod(uOceanMask, uv, 0.0).r * 255.0;
    vec2 edge = min(uv, 1.0 - uv);
    return mix(1.0, clamp((v - 128.0) / 127.0, 0.0, 1.0), smoothstep(0.0, 0.06, min(edge.x, edge.y)));
}
#endif

out vec3 fWorldPos;
out vec3 fWaveNormal;
out float fJacobian;
out float fViewDepth;
out vec2 fRestXZ;
out float fShoal;

void main()
{
    vec3 n;
    float j;
    vec3 world;
    vec4 rest;
    fShoal = 1.0;
#ifdef OCEAN
    if (uOceanRing.w > 0.5) {
        // Horizon skirt: flat, from the last ring to the far plane
        vec2 p = uOceanRing.xy + aPos.xz * (aPos.y > 0.5 ? uOceanSkirt.y : uOceanSkirt.x);
        rest = vec4(p.x, uSeaLevel, p.y, 1.0);
        world = rest.xyz;
        n = vec3(0.0, 1.0, 0.0);
        j = 1.0;
    } else {
        float q = uOceanRing.z;
        vec2 g = aPos.xz;
        vec2 d = abs(uOceanRing.xy + g * q - uOceanCamera.xz);
        // Geomorph onto the next ring's grid (OceanMeshBuilder.morph): odd grid points slide onto even ones
        float m = clamp((max(d.x, d.y) / (32.0 * q) - 0.55) / 0.25, 0.0, 1.0);
        g -= mod(g, 2.0) * m;
        vec2 p = uOceanRing.xy + g * q;
        rest = vec4(p.x, uSeaLevel, p.y, 1.0);
        fShoal = oceanShoal(p);
        world = rest.xyz + gerstnerScaled(p, uWaveTime, q * (1.0 + m), fShoal, n, j);
    }
#else
    rest = uWaterModel * vec4(aPos.x, 0.0, aPos.z, 1.0);
    world = rest.xyz + gerstner(rest.xz, uWaveTime, n, j);
    world.y += aPos.y * uSkirtDepth;
#endif
    fWorldPos = world;
    fWaveNormal = n;
    fJacobian = j;
    fRestXZ = rest.xz;
    vec4 view = viewMatrix * vec4(world, 1.0);
    fViewDepth = -view.z;
    gl_Position = projectionMatrix * view;
}

#type fragment
#version 330 core

in vec3 fWorldPos;
in vec3 fWaveNormal;
in float fJacobian;
in float fViewDepth;
in vec2 fRestXZ;
in float fShoal;

#ifdef OCEAN
uniform sampler2D uOceanMask;
uniform vec4 uOceanMaskArea;
// x: shoaling depth (m): fShoal x this is the depth under the still surface
// y: waves break in water shallower than this (m); 0 on a calm sea
// z: how many cut-outs: bounded water with cutsOcean (up to 8 oriented rectangles)
// One vector: this stage is at the GL ES 3.0 uniform budget (UniformBudgetTest)
uniform vec4 uOceanParams;
uniform vec4 uOceanCutA[8];   // centre x, centre z, half size x, half size z
uniform vec4 uOceanCutB[8];   // cos(yaw), sin(yaw) of the rectangle's axes

// 0 on the mask's border, 1 from 6 % inside it and outside the mask: the shelf's shore foam and shallow colour fade out
// towards the terrain's edge instead of stopping along a straight line (REN-84)
float oceanMaskInterior(vec2 p)
{
    if (uOceanMaskArea.z <= 0.0) return 1.0;
    vec2 uv = (p - uOceanMaskArea.xy) * uOceanMaskArea.zw;
    vec2 edge = min(uv, 1.0 - uv);
    float e = min(edge.x, edge.y);
    return e < 0.0 ? 1.0 : smoothstep(0.0, 0.06, e);
}

// False over land and dry basins (the linearly filtered mask is under 64 / 255 there) and inside cut-outs
bool oceanVisible(vec2 p)
{
    if (uOceanMaskArea.z > 0.0) {
        vec2 uv = (p - uOceanMaskArea.xy) * uOceanMaskArea.zw;
        if (all(greaterThanEqual(uv, vec2(0.0))) && all(lessThanEqual(uv, vec2(1.0))) && texture(uOceanMask, uv).r < 0.25) return false;
    }
    for (int i = 0; i < 8; ++i) {
        if (float(i) >= uOceanParams.z) break;
        vec2 d = p - uOceanCutA[i].xy;
        vec2 c = uOceanCutB[i].xy;
        vec2 local = vec2(d.x * c.x - d.y * c.y, d.x * c.y + d.y * c.x);
        if (abs(local.x) <= uOceanCutA[i].z && abs(local.y) <= uOceanCutA[i].w) return false;
    }
    return true;
}
#endif

#ifdef PICKING

#include "picking_id.glsl"
uniform float uEntityId;
out vec4 color;
void main()
{
#ifdef OCEAN
    if (!oceanVisible(fRestXZ)) discard;
#endif
    color = encodePickId(uEntityId);
}

#else

out vec4 color;

uniform mat4 projectionMatrix;
uniform mat4 viewMatrix;
uniform float uWaveTime;

// Scene copy (colour + depth) taken before the water draws
uniform sampler2D uSceneColor;
uniform sampler2D uSceneDepth;
uniform vec2 uScreenSize;
// x, y: near and far plane; z, w: where in the pixel the copied depth was sampled, from its centre. One vector: this
// stage is at the uniform budget (uOceanParams)
uniform vec4 uSceneCopy;
uniform int uSsrSteps;        // 0: IBL reflections only (quality Low)
uniform float uWaterDepth;    // absorption fallback where nothing is below
uniform vec2 uWaterFlow;      // m/s, world XZ
uniform int uReceiveShadows;

// "water" material schema
uniform vec3 uShallowColor;
uniform vec3 uDeepColor;
uniform float uAbsorptionDistance;
uniform float uWaterRoughness;
uniform float uRefractionStrength;
uniform vec2 uNormalScale;
uniform vec2 uNormalTiling;
uniform float uFoamDistance;
uniform vec3 uFoamColor;
uniform bool uSsrEnabled;
uniform sampler2D normalA;
uniform sampler2D normalB;
uniform sampler2D foam;
uniform bool uHasNormalA;
uniform bool uHasNormalB;
uniform bool uHasFoam;

#include "lighting.glsl"
#include "wind.glsl"
#include "scene_depth.glsl"

float linearDepth(float d)
{
    float z = d * 2.0 - 1.0;
    float n = uSceneCopy.x, f = uSceneCopy.y;
    return 2.0 * n * f / (f + n - z * (f - n));
}

// Weight of a sine of angular frequency w where one pixel spans fw of its coordinate: 1 well under the Nyquist limit,
// 0 past it, so distant procedural detail fades out instead of aliasing into moire (REN-84)
float bandLimit(float w, float fw)
{
    return 1.0 - smoothstep(0.785, 1.571, w * fw);
}

// Pixel footprint of a pattern coordinate
float footprint(vec2 p)
{
    return max(length(dFdx(p)), length(dFdy(p)));
}

// Slope of a procedural ripple field (no texture): sum of 4 travelling sines, band-limited to the footprint fw
vec2 rippleSlope(vec2 p, float fw)
{
    vec2 s = vec2(0.0);
    const vec2 D0 = vec2(0.80, 0.60), D1 = vec2(-0.45, 0.89), D2 = vec2(0.96, -0.28), D3 = vec2(-0.70, -0.71);
    s += D0 * cos(dot(p, D0) * 6.1 + 1.3) * 0.50 * bandLimit(6.1, fw);
    s += D1 * cos(dot(p, D1) * 9.7 + 4.1) * 0.30 * bandLimit(9.7, fw);
    s += D2 * cos(dot(p, D2) * 15.3 + 2.2) * 0.15 * bandLimit(15.3, fw);
    s += D3 * cos(dot(p, D3) * 23.9 + 0.7) * 0.08 * bandLimit(23.9, fw);
    return s;
}

// Detail slope from the two scrolling normal maps (or the procedural ripples), drifting with flow and wind
vec2 detailSlope(vec2 p, float t)
{
    vec2 drift = uWaterFlow + uWindDir * uWindSpeed * 0.03;
    vec2 pa = p * uNormalTiling.x + drift * t * uNormalTiling.x;
    vec2 pb = p * uNormalTiling.y - vec2(drift.y, -drift.x) * t * uNormalTiling.y * 0.7;
    vec2 a = uHasNormalA ? texture(normalA, pa).xy * 2.0 - 1.0 : rippleSlope(pa * 6.0, footprint(pa * 6.0)) * 0.5;
    vec2 b = uHasNormalB ? texture(normalB, pb).xy * 2.0 - 1.0 : rippleSlope(pb * 6.0 + 17.0, footprint(pb * 6.0)) * 0.5;
    return a * uNormalScale.x + b * uNormalScale.y;
}

float foamPattern(vec2 p, float t)
{
    vec2 q = p * 0.35 + uWaterFlow * t * 0.35;
    if (uHasFoam) return texture(foam, q).r;
    float pattern = sin(q.x * 13.0 + sin(q.y * 7.0)) * sin(q.y * 11.0 + sin(q.x * 5.0 + t));
    return clamp(0.5 + 0.5 * pattern * bandLimit(20.0, footprint(q)), 0.0, 1.0);
}

vec2 projectToUv(vec3 viewPos)
{
    vec4 clip = projectionMatrix * vec4(viewPos, 1.0);
    return clip.xy / clip.w * 0.5 + 0.5;
}

// Interleaved gradient noise: each pixel starts its march at a different fraction of a step, so the step pattern
// does not band the reflection
float ssrDither()
{
    return fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));
}

// Screen-space reflection (task 8): view-space march against the scene depth copy, binary refine; rgb =
// radiance, a = confidence (0 on a miss, faded at screen edges, far along the ray and for rays toward the camera).
// The steps grow quadratically from a few centimetres next to the surface, where floating objects and walls meet it,
// to a few metres at SSR_MAX_DISTANCE, so the same step count finds both.
const float SSR_MAX_DISTANCE = 60.0;
const float SSR_DETAIL = 0.3; // share of the detail normal the SSR ray follows

vec4 screenSpaceReflection(vec3 worldPos, vec3 R)
{
    if (!uSsrEnabled || uSsrSteps <= 0) return vec4(0.0);
    vec3 origin = (viewMatrix * vec4(worldPos, 1.0)).xyz;
    vec3 dir = normalize(mat3(viewMatrix) * R);
    if (dir.z > 0.6) return vec4(0.0); // towards the camera: nothing on screen to reflect
    float steps = float(uSsrSteps);
    float jitter = ssrDither();
    float prevT = 0.0;
    for (int i = 0; i < 64; ++i) {
        if (i >= uSsrSteps) break;
        float s = (float(i) + jitter) / steps;
        float t = SSR_MAX_DISTANCE * s * s + 0.02;
        vec3 p = origin + dir * t;
        if (p.z > -uSceneCopy.x) break;
        vec2 uv = projectToUv(p);
        if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) break;
        float behind = -p.z - linearDepth(texture(uSceneDepth, uv).r);
        // Crossed a surface during this step: the ray is behind it by no more than the step's own depth change
        if (behind > 0.0 && behind < (t - prevT) * abs(dir.z) + 0.15 + t * 0.02) {
            float lo = prevT, hi = t;
            for (int r = 0; r < 5; ++r) {
                float mid = 0.5 * (lo + hi);
                vec3 m = origin + dir * mid;
                if (-m.z > linearDepth(texture(uSceneDepth, projectToUv(m)).r)) hi = mid; else lo = mid;
            }
            vec2 hitUv = projectToUv(origin + dir * hi);
            vec2 edge = smoothstep(vec2(0.0), vec2(0.08), hitUv) * (1.0 - smoothstep(vec2(0.92), vec2(1.0), hitUv));
            float fade = edge.x * edge.y * (1.0 - smoothstep(0.2, 0.6, dir.z))
                * (1.0 - smoothstep(0.7 * SSR_MAX_DISTANCE, SSR_MAX_DISTANCE, hi));
            return vec4(iblDecode(texture(uSceneColor, hitUv).rgb), clamp(fade, 0.0, 1.0));
        }
        prevT = t;
    }
    return vec4(0.0);
}

void main()
{
#ifdef OCEAN
    if (!oceanVisible(fRestXZ)) discard;
#endif
    vec3 V = normalize(uCameraPos - fWorldPos);
    vec3 geomN = normalize(fWaveNormal);
    vec2 slope = detailSlope(fRestXZ, uWaveTime);
    vec3 N = normalize(geomN + vec3(-slope.x, 0.0, -slope.y));
    if (dot(N, V) < 0.0) N = geomN; // grazing detail must not flip the surface away

    // Scene behind the water
    vec2 uv = gl_FragCoord.xy / uScreenSize;

    // Seen from below (REN-29 §6.6, REN-39): Snell's window. Inside the cone of the 48.6° critical angle the world above
    // shows through, refracted; outside it the surface totally reflects the water body. The reflected body gets the
    // underwater fog (fog.glsl mode 4) of the water between the camera and the surface; the world above was already
    // fogged over that same stretch when it was drawn, so it is not fogged again.
    if (dot(uCameraPos - fWorldPos, geomN) < 0.0) {
        vec3 Nb = -N;
        float window = smoothstep(0.60, 0.72, max(dot(Nb, V), 0.0)); // cos(48.6°) = 0.66
        vec2 aboveUv = clamp(uv - Nb.xz * uRefractionStrength * 0.5, vec2(0.001), vec2(0.999));
        vec3 above = iblDecode(texture(uSceneColor, aboveUv).rgb);
        vec3 Lb = normalize(-uSunDirection);
        vec3 bodyBelow = uDeepColor * (uAmbientLight + uSunColor * max(Lb.y, 0.0));
        vec3 throughWindow = above * uShallowColor;
        vec3 mappedBody = toneMap(bodyBelow);
        vec3 mappedAbove = toneMap(throughWindow);
        color = vec4(mix(applyFog(mappedBody, uCameraPos, fWorldPos), mappedAbove, window), 1.0);
        return;
    }
    float waterZ = fViewDepth;
    vec3 behind = sceneBehind(uSceneDepth, uSceneCopy.zw);
    bool beside = behind.xy != vec2(0.0) || behind.z > 1.0;
    uv += behind.xy / uScreenSize;
    float rawDepth = behind.z;
    float thickness = rawDepth >= 1.0 ? uWaterDepth : max(linearDepth(rawDepth) - waterZ, 0.0);
#ifdef OCEAN
    float interior = oceanMaskInterior(fRestXZ);
    thickness = mix(uWaterDepth, thickness, interior);
#endif
    vec2 refractUv = clamp(uv + N.xz * uRefractionStrength * clamp(thickness, 0.0, 1.0), vec2(0.001), vec2(0.999));
    float refractDepth = texture(uSceneDepth, refractUv).r;
    // Object above the surface: no halo. At the edge of one: the depth found beside it stays
    if (beside || (refractDepth < 1.0 && linearDepth(refractDepth) < waterZ)) refractUv = uv;
    else if (refractDepth < 1.0) thickness = max(linearDepth(refractDepth) - waterZ, 0.0);
#ifdef OCEAN
    thickness = mix(uWaterDepth, thickness, interior);
#endif
    vec3 refracted = iblDecode(texture(uSceneColor, refractUv).rgb);

    // Light reaching the water body
    vec3 L = normalize(-uSunDirection);
    float sunLit = uReceiveShadows == 1 ? sunShadow(fWorldPos, fViewDepth, geomN, L) : 1.0;
    vec3 bodyLight = uAmbientLight + uSunColor * max(L.y, 0.0) * sunLit;
    if (uEnvEnabled == 1) bodyLight += iblIrradiance(vec3(0.0, 1.0, 0.0)) / PI * uEnvSkyLight;

    // Beer-Lambert absorption towards the deep colour
    float absorbed = 1.0 - exp(-thickness / max(uAbsorptionDistance, 0.01));
    vec3 body = mix(refracted * uShallowColor, uDeepColor * bodyLight, absorbed);

    // Reflections: IBL always, SSR where the scene has the reflected point
    vec3 R = reflect(-V, N);
    R.y = abs(R.y);
    vec3 envReflection = uEnvEnabled == 1 ? iblSpecularRadiance(R, uWaterRoughness) * uEnvReflection : uFogColor * 0.8;
    // SSR follows the waves and only part of the detail ripples, so the reflected objects stay recognisable
    vec3 Nssr = normalize(geomN + vec3(-slope.x, 0.0, -slope.y) * SSR_DETAIL);
    vec3 Rssr = reflect(-V, Nssr);
    Rssr.y = abs(Rssr.y);
    vec4 ssr = screenSpaceReflection(fWorldPos, Rssr);
    vec3 reflection = mix(envReflection, ssr.rgb, ssr.a);

    float NdotV = max(dot(N, V), 0.0);
    vec3 F0 = vec3(0.02);
    float F = fresnelSchlick(NdotV, F0).r;
    vec3 surface = mix(body, reflection, F);

    // Sun and local light speculars (GGX)
    vec3 H = normalize(V + L);
    float rough = max(uWaterRoughness, 0.02);
    vec3 sunSpec = DistributionGGX(N, H, rough) * GeometrySmith(N, V, L, rough) * fresnelSchlick(max(dot(H, V), 0.0), F0)
        / (4.0 * NdotV * max(dot(N, L), 0.0) + 0.001) * uSunColor * max(dot(N, L), 0.0) * sunLit;
    surface += sunSpec + localLighting(fWorldPos, N, V, geomN, F0, vec3(0.0), rough, 0.0);

    // Foam: shoreline / intersections and steep crests, masked by a scrolling pattern
    float shore = 1.0 - smoothstep(0.0, max(uFoamDistance, 0.001), thickness);
    float crest = 1.0 - smoothstep(0.2, 0.6, fJacobian);
#ifdef OCEAN
    // Surf where the sea is shallower than the breaking depth of its waves: none on a calm sea, none in open water
    float breakDepth = uOceanParams.y;
    if (uOceanParams.x > 0.0 && breakDepth > 0.0) {
        float depth = fShoal * uOceanParams.x;
        float surf = 1.0 - smoothstep(0.5 * breakDepth, breakDepth, depth);
        crest = max(crest, surf * (1.0 - smoothstep(0.9, 1.0, fShoal)) * 0.6);
    }
#endif
    float foamAmount = clamp((shore + crest) * foamPattern(fRestXZ, uWaveTime) * 1.6, 0.0, 1.0);
    surface = mix(surface, uFoamColor * bodyLight, foamAmount);

    // Same output transform as the mesh shader (tone.glsl), then fog
    vec3 mapped = toneMap(surface);
    color = vec4(applyFog(mapped, uCameraPos, fWorldPos), 1.0);
}

#endif
