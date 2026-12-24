// Where the clouds are, after cloud_common.glsl: with VOLUMETRIC the 3D clouds (cloud_march.glsl), else the flat layer's
// sheet (clouds.glsl). cloud_shadow.glsl casts the shadow of either.

uniform sampler2D uWeather;

#ifdef VOLUMETRIC
uniform sampler3D uShape;
uniform sampler3D uDetail;

// Per metre, in the middle of a dense cloud
const float EXTINCTION = 0.03;
const float DETAIL_REPEAT = 0.13;
const float DETAIL_STRENGTH = 1.5;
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
#else
uniform sampler2D uShape;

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

// A thicker layer is more opaque; cumulus are denser than stratus sheets
float flatThickness() {
    return uThickness / 1000.0 * mix(0.6, 1.4, uCloudType);
}
#endif
