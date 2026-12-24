// The cloud layer's parameters, geometry and light, shared by the flat layer (clouds.glsl), the march (cloud_march.glsl),
// its resolve (cloud_resolve.glsl), composite (cloud_composite.glsl) and shadow (cloud_shadow.glsl). Mirrors com.pafoid.skate.engine.render.clouds.CloudMath and CloudLighting
// (CloudMathTest covers the math).

uniform vec3 uCameraPos;
uniform float uGroundHeight;
uniform float uPlanetRadius;
uniform float uAltitude;
uniform float uThickness;
uniform float uCoverage;
uniform float uDensity;
uniform float uCloudType;
uniform float uShapeScale;
uniform float uWeatherScale;
uniform float uErosion;
uniform vec2 uWindOffset;
uniform vec2 uEvolution;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform float uSunScattering;
uniform vec3 uAmbientColor;
uniform float uForwardG;
uniform float uBackG;
uniform float uPowder;
uniform vec3 uTint;
uniform float uFade;
uniform float uFadeDistance;
uniform float uFogSkyDistance;

#include "fog.glsl"

const float PI = 3.14159265;
// Kilometres: the scene distance of a pixel that shows the sky
const float NO_SCENE = 1000.0;

float remap(float v, float lo, float hi) {
    return (v - lo) / max(hi - lo, 1e-6);
}

// Distance to the sphere uAltitude above the ground along a unit ray; -1 when it is missed. Never subtracts squares of
// the planet radius, which a float cannot hold.
float shellDistance(float cameraHeight, float dirY, float altitude) {
    float b = (uPlanetRadius + cameraHeight) * dirY;
    float c = (cameraHeight - altitude) * (2.0 * uPlanetRadius + cameraHeight + altitude);
    float disc = b * b - c;
    if (disc < 0.0) return -1.0;
    float root = sqrt(disc);
    if (c < 0.0) return b >= 0.0 ? -c / (b + root) : root - b;
    return b >= 0.0 ? -1.0 : c / (root - b);
}

float henyeyGreenstein(float cosTheta, float g) {
    float g2 = g * g;
    return (1.0 - g2) / (4.0 * PI * pow(max(1.0 + g2 - 2.0 * g * cosTheta, 1e-6), 1.5));
}

float dualPhase(float cosTheta) {
    return (0.7 * henyeyGreenstein(cosTheta, uForwardG) + 0.3 * henyeyGreenstein(cosTheta, -uBackG)) * 4.0 * PI;
}

// Metres above the ground at distance t along the ray, which rises over the curved planet.
float layerHeight(float cameraHeight, float dirY, float t) {
    return cameraHeight + t * dirY + t * t * (1.0 - dirY * dirY) / (2.0 * (uPlanetRadius + cameraHeight));
}

// Where the ray is inside the layer: (enter, exit), x -1 when it misses it.
vec2 shellSegment(float cameraHeight, float dirY) {
    float top = uAltitude + uThickness;
    if (cameraHeight < uAltitude)
        return vec2(shellDistance(cameraHeight, dirY, uAltitude), shellDistance(cameraHeight, dirY, top));
    if (cameraHeight > top) {
        float enter = shellDistance(cameraHeight, dirY, top);
        float bottom = shellDistance(cameraHeight, dirY, uAltitude);
        return vec2(enter, bottom < 0.0 ? enter + uThickness * 4.0 : bottom);
    }
    float up = shellDistance(cameraHeight, dirY, top);
    float down = shellDistance(cameraHeight, dirY, uAltitude);
    return vec2(0.0, down >= 0.0 ? min(up, down) : up);
}

float distanceFade(float t) {
    return (1.0 - smoothstep(uFadeDistance * 0.3, uFadeDistance, t)) * uFade;
}

// The farthest of four scene samples around uv, so a pixel that shows any sky counts as sky
float farthestDepth(sampler2D depths, vec2 uv, vec2 texel) {
    return max(
        max(texture(depths, uv + texel * vec2(-1.0, -1.0)).r, texture(depths, uv + texel * vec2(1.0, -1.0)).r),
        max(texture(depths, uv + texel * vec2(-1.0, 1.0)).r, texture(depths, uv + texel * vec2(1.0, 1.0)).r));
}

// Kilometres from the camera to what a depth sample shows
float sceneKilometres(mat4 invViewProj, vec2 uv, float depth) {
    if (depth >= 1.0) return NO_SCENE;
    vec4 p = invViewProj * vec4(vec3(uv, depth) * 2.0 - 1.0, 1.0);
    return min(distance(p.xyz / p.w, uCameraPos) / 1000.0, NO_SCENE);
}
