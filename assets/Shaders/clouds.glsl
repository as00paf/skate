#type vertex
#version 330 core
layout (location = 0) in vec2 aPos;

out vec3 fNear;
out vec3 fFar;

uniform mat4 uInvViewProj;

vec3 unproject(vec2 ndc, float z) {
    vec4 p = uInvViewProj * vec4(ndc, z, 1.0);
    return p.xyz / p.w;
}

// At the far plane, depth-tested LEQUAL without writing: only sky pixels (depth 1) get clouds
void main() {
    fNear = unproject(aPos, -1.0);
    fFar = unproject(aPos, 1.0);
    gl_Position = vec4(aPos, 1.0, 1.0);
}

#type fragment
#version 330 core
in vec3 fNear;
in vec3 fFar;
out vec4 color;

// Mirrors com.pafoid.skate.engine.render.clouds.CloudMath and CloudLighting (CloudMathTest covers the math)
uniform sampler2D uWeather;
uniform sampler2D uShape;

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

float flatDensity(vec2 xz) {
    vec4 weather = texture(uWeather, xz / uWeatherScale);
    float coverage = clamp(uCoverage * (0.5 + weather.r), 0.0, 1.0);
    vec2 uv = (xz + uEvolution) / uShapeScale;
    vec4 shape = texture(uShape, uv);
    float detail = dot(texture(uShape, uv * 4.0 + 0.37).gba, vec3(0.625, 0.25, 0.125));
    float base = clamp(remap(shape.r, 1.0 - coverage, 1.0), 0.0, 1.0);
    float eroded = clamp(remap(base, detail * uErosion * (1.0 - base), 1.0), 0.0, 1.0);
    return eroded * uDensity * mix(1.0, weather.b, 0.5);
}

void main() {
    if (uFogMode == 4) discard;
    vec3 dir = normalize(fFar - fNear);
    float height = uCameraPos.y - uGroundHeight;
    float base = shellDistance(height, dir.y, uAltitude);
    if (base < 0.0) discard;
    float fade = (1.0 - smoothstep(uFadeDistance * 0.3, uFadeDistance, base)) * uFade;
    if (fade <= 0.0) discard;

    vec2 xz = uCameraPos.xz + dir.xz * base + uWindOffset;
    float density = flatDensity(xz);
    if (density <= 0.001) discard;

    // A thicker layer is more opaque; cumulus are denser than stratus sheets
    float thick = uThickness / 1000.0 * mix(0.6, 1.4, uCloudType);
    float opticalDepth = density * 3.0 * thick;
    float alpha = (1.0 - exp(-opticalDepth)) * fade;

    // Two samples towards the sun stand in for the march: darker where the sun-ward cloud is denser
    vec3 sun = normalize(uSunDir);
    vec2 toSun = sun.xz / max(sun.y, 0.15) * uThickness * 0.5;
    float sunward = flatDensity(xz + toSun * 0.5) + flatDensity(xz + toSun);
    float sunDepth = (density * 0.5 + sunward) * 1.5 * thick;
    float beer = max(exp(-sunDepth), 0.7 * exp(-sunDepth * 0.25));
    float powder = mix(1.0, 1.0 - exp(-2.0 * opticalDepth), uPowder);
    float daylight = smoothstep(-0.1, 0.05, sun.y);
    vec3 direct = uSunColor * uSunScattering * dualPhase(dot(dir, sun)) * beer * powder * daylight;

    vec3 ambient = uAmbientColor * mix(1.0, 0.55, clamp(density, 0.0, 1.0));
    vec3 cloud = (direct + ambient) * uTint;

    // The sky behind fogs at the far plane, so the clouds never fog more than it does
    vec3 point = uCameraPos + dir * min(base, uFogSkyDistance);
    cloud = applyFog(cloud, uCameraPos, point);

    color = vec4(cloud * alpha, alpha);
}
