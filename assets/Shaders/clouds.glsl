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

#include "cloud_common.glsl"
#include "cloud_density.glsl"

void main() {
    if (uFogMode == 4) discard;
    vec3 dir = normalize(fFar - fNear);
    float height = uCameraPos.y - uGroundHeight;
    float base = shellDistance(height, dir.y, uAltitude);
    if (base < 0.0) discard;
    float fade = distanceFade(base);
    if (fade <= 0.0) discard;

    vec2 xz = uCameraPos.xz + dir.xz * base + uWindOffset;
    float density = flatDensity(xz);
    if (density <= 0.001) discard;

    float thick = flatThickness();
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
