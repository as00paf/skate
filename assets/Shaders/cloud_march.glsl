#type vertex
#version 330 core
layout (location = 0) in vec2 aPos;

out vec3 fNear;
out vec3 fFar;
out vec2 fUv;

uniform mat4 uInvViewProj;

vec3 unproject(vec2 ndc, float z) {
    vec4 p = uInvViewProj * vec4(ndc, z, 1.0);
    return p.xyz / p.w;
}

void main() {
    fNear = unproject(aPos, -1.0);
    fFar = unproject(aPos, 1.0);
    fUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}

#type fragment
#version 330 core
in vec3 fNear;
in vec3 fFar;
in vec2 fUv;

// rgb light scattered towards the eye, a what the clouds hide of the scene behind them
layout (location = 0) out vec4 cloud;
// Kilometres along the ray: r the clouds, g the scene the march stopped at (NO_SCENE: the sky)
layout (location = 1) out vec4 info;

uniform mat4 uInvViewProj;
uniform sampler2D uWeather;
uniform sampler3D uShape;
uniform sampler3D uDetail;
uniform sampler2D uSceneDepth;
uniform vec2 uSceneTexel;
// Width of one march pixel at a distance of one metre
uniform float uPixelAngle;
uniform int uSteps;
uniform int uSunSteps;

#include "cloud_common.glsl"

const float NO_SCENE = 1000.0;
// Per metre, in the middle of a dense cloud
const float EXTINCTION = 0.03;
// How far towards the sun a sample looks for cloud, in layer thicknesses
const float SUN_REACH = 1.2;
const float DETAIL_REPEAT = 0.13;
const float DETAIL_STRENGTH = 1.5;
const int OCTAVES = 3;
const float SHAPE_TEXELS = 128.0;
const float DETAIL_TEXELS = 32.0;

float heightGradient(float type, float h) {
    float stratus = smoothstep(0.0, 0.08, h) * (1.0 - smoothstep(0.15, 0.3, h));
    float cumulus = smoothstep(0.0, 0.15, h) * (1.0 - smoothstep(0.6, 0.95, h));
    return mix(stratus, cumulus, type);
}

// xz with the wind already added; y in metres above the layer's base
float cloudDensity(vec3 p, float footprint, bool fine) {
    float h = p.y / uThickness;
    if (h <= 0.0 || h >= 1.0) return 0.0;
    vec4 weather = textureLod(uWeather, p.xz / uWeatherScale, 0.0);
    float type = clamp(uCloudType + (weather.g - 0.5) * 0.5, 0.0, 1.0);
    float coverage = clamp(uCoverage * (0.5 + weather.r), 0.0, 1.0);
    float gradient = heightGradient(type, h);
    if (gradient * coverage <= 0.0) return 0.0;

    vec3 uvw = (p.xzy + vec3(uEvolution, 0.0)) / uShapeScale;
    vec4 shape = textureLod(uShape, uvw, max(log2(footprint * SHAPE_TEXELS / uShapeScale), 0.0));
    float cells = dot(shape.gba, vec3(0.625, 0.25, 0.125));
    float body = clamp(remap(shape.r, cells - 1.0, 1.0), 0.0, 1.0) * gradient;
    float density = clamp(remap(body, 1.0 - coverage, 1.0), 0.0, 1.0);
    if (density <= 0.0) return 0.0;

    if (fine && uErosion > 0.0) {
        float repeat = uShapeScale * DETAIL_REPEAT;
        vec3 detail = textureLod(uDetail, uvw / DETAIL_REPEAT, max(log2(footprint * DETAIL_TEXELS / repeat), 0.0)).rgb;
        float billows = smoothstep(0.2, 0.8, dot(detail, vec3(0.625, 0.25, 0.125)));
        // Wisps at the base, billows above
        float eaten = mix(billows, 1.0 - billows, clamp(h * 5.0, 0.0, 1.0));
        density = clamp(remap(density, eaten * min(uErosion * DETAIL_STRENGTH, 0.95) * (1.0 - density), 1.0), 0.0, 1.0);
    }
    return density * uDensity * mix(1.0, weather.b, 0.5);
}

float sunDepth(vec3 p, vec3 sun, float footprint) {
    float stride = uThickness * SUN_REACH / (exp2(float(uSunSteps)) - 1.0);
    float travelled = 0.0;
    float depth = 0.0;
    for (int i = 0; i < uSunSteps; i++) {
        vec3 q = p + sun * (travelled + stride * 0.5);
        if (q.y >= uThickness || q.y <= 0.0) break;
        depth += cloudDensity(q, max(footprint, stride * 0.25), i < 2) * stride;
        travelled += stride;
        stride *= 2.0;
    }
    return depth * EXTINCTION;
}

// Each octave of light that has scattered more often passes thicker cloud and has forgotten more of its direction.
// The energies add up to 1, so a cloud in full sun is as bright as its phase says
float sunLight(float depth, vec3 phases) {
    float light = 0.0;
    float energy = 4.0 / 7.0;
    float reach = 1.0;
    for (int i = 0; i < OCTAVES; i++) {
        light += energy * phases[i] * exp(-depth * reach);
        energy *= 0.5;
        reach *= 0.25;
    }
    return light;
}

float octavePhase(float cosTheta, float spread) {
    return (0.7 * henyeyGreenstein(cosTheta, uForwardG * spread)
        + 0.3 * henyeyGreenstein(cosTheta, -uBackG * spread)) * 4.0 * PI;
}

// The farthest of four scene samples in this pixel, so a pixel that shows any sky marches all the way
float sceneDistance() {
    vec2 texel = uSceneTexel;
    float depth = max(
        max(texture(uSceneDepth, fUv + texel * vec2(-1.0, -1.0)).r, texture(uSceneDepth, fUv + texel * vec2(1.0, -1.0)).r),
        max(texture(uSceneDepth, fUv + texel * vec2(-1.0, 1.0)).r, texture(uSceneDepth, fUv + texel * vec2(1.0, 1.0)).r));
    if (depth >= 1.0) return NO_SCENE * 1000.0;
    vec4 p = uInvViewProj * vec4(vec3(fUv, depth) * 2.0 - 1.0, 1.0);
    return distance(p.xyz / p.w, uCameraPos);
}

float interleavedNoise(vec2 pixel) {
    return fract(52.9829189 * fract(dot(pixel, vec2(0.06711056, 0.00583715))));
}

void main() {
    cloud = vec4(0.0);
    float scene = sceneDistance();
    info = vec4(NO_SCENE, scene / 1000.0, 0.0, 0.0);
    if (uFogMode == 4) return;

    vec3 dir = normalize(fFar - fNear);
    float cameraHeight = uCameraPos.y - uGroundHeight;
    vec2 segment = shellSegment(cameraHeight, dir.y);
    float end = min(min(segment.y, scene), uFadeDistance);
    if (segment.x < 0.0 || end <= segment.x) return;
    float fade = distanceFade(segment.x);
    if (fade <= 0.0) return;

    vec3 sun = normalize(uSunDir);
    float cosTheta = dot(dir, sun);
    vec3 phases = vec3(octavePhase(cosTheta, 1.0), octavePhase(cosTheta, 0.5), octavePhase(cosTheta, 0.25));
    vec3 direct = uSunColor * uSunScattering * smoothstep(-0.1, 0.05, sun.y);
    // Dark edges show on clouds lit from behind the viewer; towards the sun they would hide the silver lining
    float powder = uPowder * smoothstep(0.7, -0.3, cosTheta);

    float stride = (end - segment.x) / float(uSteps);
    float t = segment.x + stride * interleavedNoise(gl_FragCoord.xy);
    float transmittance = 1.0;
    vec3 light = vec3(0.0);
    float weighted = 0.0;
    float weight = 0.0;
    bool searching = true;
    int misses = 0;
    for (int i = 0; i < uSteps + 8 && t < end; i++) {
        vec3 p = vec3(uCameraPos.x + dir.x * t + uWindOffset.x, layerHeight(cameraHeight, dir.y, t) - uAltitude,
            uCameraPos.z + dir.z * t + uWindOffset.y);
        float footprint = t * uPixelAngle;
        float density = cloudDensity(p, footprint, !searching);
        if (searching) {
            if (density > 0.0) {
                searching = false;
                misses = 0;
                t = max(t - stride, segment.x);
            } else {
                t += stride * 2.0;
            }
            continue;
        }
        if (density > 0.0) {
            misses = 0;
            float depth = sunDepth(p, sun, footprint);
            float edge = mix(1.0, 1.0 - exp(-2.0 * (depth + density * EXTINCTION * uThickness * 0.05)), powder);
            float h = p.y / uThickness;
            vec3 luminance = (direct * sunLight(depth, phases) * edge + uAmbientColor * mix(0.45, 1.0, h)) * uTint;
            float passed = exp(-density * EXTINCTION * stride);
            float scattered = transmittance * (1.0 - passed);
            light += luminance * scattered;
            weighted += t * scattered;
            weight += scattered;
            transmittance *= passed;
            if (transmittance < 0.01) {
                transmittance = 0.0;
                break;
            }
        } else if (++misses >= 3) {
            searching = true;
        }
        t += stride;
    }
    if (weight <= 0.0) return;

    float alpha = (1.0 - transmittance) * fade;
    float distanceToCloud = weighted / weight;
    // The sky behind fogs at the far plane, so the clouds never fog more than it does
    vec3 point = uCameraPos + dir * min(distanceToCloud, uFogSkyDistance);
    vec3 color = applyFog(light / (1.0 - transmittance), uCameraPos, point);
    cloud = vec4(color * alpha, alpha);
    info.r = distanceToCloud / 1000.0;
}
