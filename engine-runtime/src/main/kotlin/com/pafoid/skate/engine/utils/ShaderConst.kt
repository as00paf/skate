package com.pafoid.skate.engine.utils

object ShaderConst {
    const val SPLITTER_REGEX = "(#type)( )+([a-zA-Z]+)"
    const val TYPE_DELIMITER = "#type"
    const val EOL_DELIMITER = "\r\n"
    const val TYPE_DELIMITER_COUNT = 6
    const val FRAGMENT = "fragment"
    const val VERTEX = "vertex"

    enum class Attribs(name: String) {
        POSITION("aPos"),           //0
        TEX_COORDS("aTexCoords"),   //1
        NORMAL("aNormal"),          //2
        TANGENT("aTangent"),        //3
        COLOR("aColor"),            //4
        TEX_COORDS_1("aTexCoords1"),//5
        JOINTS("aJoints"),          //6
        WEIGHTS("aWeights"),        //7
        TEX_ID("aTexId"),           //8
        ENTITY_ID("aEntityId"),     //9
    }

    object Uniforms {
        const val PROGRESS = "uProgress"
        const val ALPHA = "uAlpha"
        const val IMAGE_SCALE = "uImageScale"
        const val IMAGE_SRGB = "uImageSrgb"
        const val TEXTURE = "uTexture"
        const val USE_BATCH = "uUseBatchId"

        const val TEXTURES = "uTextures"
        const val TEXTURE_SCALE = "uTextureScale"

        const val LIGHT_POSITION = "lightPosition"
        const val LIGHT_COLOR = "lightColor"
        const val AMBIENT_LIGHT = "uAmbientLight"

        const val LIGHT_COUNT = "uLightCount"
        const val OBJECT_LIGHT_COUNT = "uObjLightCount"
        const val OBJECT_LIGHTS = "uObjLights"

        const val SKY_TINT = "u_skyTint"
        const val SKY_EXPOSURE = "u_exposure"
        const val HDRI_TEXTURE= "u_hdriTexture"

        const val SUN_DIRECTION = "uSunDirection"
        const val SUN_COLOR = "uSunColor"

        const val TONE_CURVE = "uToneCurve"
        const val EXPOSURE_EV = "uExposureEv"

        const val FOG_COLOR = "uFogColor"
        const val FOG_DENSITY = "uFogDensity"
        const val FOG_MODE = "uFogMode"
        const val FOG_START = "uFogStart"
        const val FOG_END = "uFogEnd"
        const val FOG_HEIGHT = "uFogHeight"
        const val FOG_HEIGHT_FALLOFF = "uFogHeightFalloff"
        const val FOG_SKY_DISTANCE = "uFogSkyDistance"

        const val BASE_COLOR = "uBaseColor"
        const val BASE_COLOR_TEXTURE = "u_BaseColorTexture"
        const val BASE_COLOR_FACTOR = "u_BaseColorFactor"

        const val HAS_BASE_COLOR_TEXTURE = "uHasBaseColorTexture"

        const val METALLIC_ROUGHNESS_TEXTURE = "u_MetallicRoughnessTexture"
        const val HAS_METALLIC_ROUGHNESS_TEXTURE = "u_HasMetallicRoughnessTexture"
        const val METALLIC_FACTOR = "u_MetallicFactor"
        const val ROUGHNESS_FACTOR = "u_RoughnessFactor"

        const val EMISSIVE_TEXTURE = "u_EmissiveTexture"
        const val HAS_EMISSIVE_TEXTURE = "u_HasEmissiveTexture"
        const val BASE_COLOR_TEXTURE_SRGB = "u_BaseColorTextureSrgb"
        const val EMISSIVE_TEXTURE_SRGB = "u_EmissiveTextureSrgb"
        const val EMISSIVE_FACTOR = "u_EmissiveFactor"

        const val AO_TEXTURE = "u_AOTexture"
        const val HAS_AO_TEXTURE = "u_HasAOTexture"

        const val HAS_SKIN = "u_HasSkin"
        const val JOINT_MATRICES = "u_JointMatrices"

        const val VIEW = "uView"
        const val ENTITY_ID = "uEntityId"
        const val SELECTED = "uSelected"

        const val SCENE_DEPTH = "uSceneDepth"
        const val INVERSE_PROJECTION = "uInverseProjection"
        const val INV_TARGET_SIZE = "uInvTargetSize"
        const val OUTLINE_HOVER = "uOutlineHover"
        const val SELECTION_MASK = "uSelectionMask"
        const val OUTLINE_WIDTH = "uOutlineWidth"
        const val HOVER_WIDTH = "uHoverWidth"
        const val OUTLINE_COLOR = "uOutlineColor"
        const val HOVER_OPACITY = "uHoverOpacity"
        const val OCCLUDED_OPACITY = "uOccludedOpacity"

        const val CAMERA_POSITION = "uCameraPos"
        const val PROJECTION = "uProjection"
        const val PROJECTION_MATRIX = "projectionMatrix"
        const val VIEW_MATRIX = "viewMatrix"
        const val TRANSFORMATION_MATRIX = "transformationMatrix"

        const val ALPHA_MODE = "u_AlphaMode"
        const val ALPHA_CUTOFF = "u_AlphaCutoff"

        const val NORMAL_MAP = "u_NormalMap"
        const val HAS_NORMAL_MAP = "u_HasNormalMap"

        const val LIGHT_SPACE_MATRIX = "uLightSpaceMatrix"
        const val MODEL_MATRIX = "uModelMatrix"

        /** See `shader_3d_default.glsl`. */
        const val CASCADE_SHADOW_MAP = "uCascadeShadowMap"
        const val LOCAL_SHADOW_MAP = "uLocalShadowMap"
        const val CASCADE_COUNT = "uCascadeCount"
        const val CASCADE_MATRICES = "uCascadeMatrices"
        const val CASCADE_SPLITS = "uCascadeSplits"
        const val CASCADE_NORMAL_OFFSET = "uCascadeNormalOffset"
        const val CASCADE_DEPTH_BIAS = "uCascadeDepthBias"
        const val SHADOW_TEXEL_SIZE = "uShadowTexelSize"
        const val SHADOW_FADE_START = "uShadowFadeStart"
        const val PCF_RADIUS = "uPcfRadius"
        const val SHADOWED_LIGHT_COUNT = "uShadowedLightCount"
        const val SHADOW_LIGHT_INDEX = "uShadowLightIndex"
        const val SHADOW_LIGHT_BASE = "uShadowLightBase"
        const val SHADOW_LIGHT_TEXEL = "uShadowLightTexel"
        const val LOCAL_SHADOW_MATRICES = "uLocalShadowMatrices"
        const val LOCAL_SHADOW_TEXEL_SIZE = "uLocalShadowTexelSize"

        const val BLOOM_INTENSITY = "uBloomIntensity"
        const val BLOOM_THRESHOLD = "uBloomThreshold"

        const val ACES_EXPOSURE = "uAcesExposure"

        const val GAMMA_VALUE = "uGamma"

        const val FXAA_TEXEL_SIZE = "uTexelSize"
        const val FXAA_STRENGTH = "uFxaaStrength"
        const val FXAA_EDGE_THRESHOLD = "uFxaaEdgeThreshold"
        const val FXAA_EDGE_THRESHOLD_MIN = "uFxaaEdgeThresholdMin"

        /** Radius in UV units. */
        const val SSAO_RADIUS = "uSsaORadius"
        const val SSAO_INTENSITY = "uSsaOIntensity"
        const val SSAO_DEPTH_TEXTURE = "uDepthTexture"

        /** Must match the unit the shadow map is bound to. */
        const val SHADOW_TEXTURE_UNIT = 5

        const val LOCAL_SHADOW_TEXTURE_UNIT = 6

        const val ENV_ENABLED = "uEnvEnabled"
        const val ENV_SH = "uEnvSH"
        const val ENV_ROTATION = "uEnvRotation"
        const val ENV_MAX_LOD = "uEnvMaxLod"
        const val ENV_REFLECTION = "uEnvReflection"
        const val ENV_SKY_LIGHT = "uEnvSkyLight"
        const val ENV_SKY_SCALE = "uEnvSkyScale"
        const val ENV_PREFILTERED = "uEnvPrefiltered"
        const val ENV_SKY = "uEnvSky"
        const val ENV_BRDF_LUT = "uEnvBrdfLut"
        const val ENV_PREFILTERED_UNIT = 7
        const val ENV_SKY_UNIT = 8
        const val ENV_BRDF_LUT_UNIT = 9

        const val WIND_DIR = "uWindDir"
        const val WIND_SPEED = "uWindSpeed"
        const val WIND_GUST = "uWindGust"
        const val WIND_TURBULENCE = "uWindTurbulence"
        const val WIND_TIME = "uWindTime"

        const val WIND_PROFILE = "uWindProfile"
        const val WIND_BEND = "uWindBend"
        const val WIND_HEIGHT = "uWindHeight"

        const val FOLIAGE_FADE = "uFoliageFade"
        const val FOLIAGE_TINT = "uFoliageTint"
        const val IMPOSTOR_FRAME = "uImpostorFrame"

        /** Up to 4 Gerstner waves as separate uniforms so every backend maps them the same: `uWaveA<i>` = (dirX, dirZ, k, amplitude), `uWaveB<i>` = (Q, ω, 0, 0). */
        const val WAVE_COUNT = "uWaveCount"
        val WAVE_A = Array(4) { "uWaveA$it" }
        val WAVE_B = Array(4) { "uWaveB$it" }
        const val WATER_MODEL = "uWaterModel"
        const val WATER_TIME = "uWaveTime"
        const val WATER_SKIRT_DEPTH = "uSkirtDepth"
        const val WATER_RECEIVE_SHADOWS = "uReceiveShadows"
        const val WATER_FLOW = "uWaterFlow"
        const val WATER_DEPTH = "uWaterDepth"
        const val WATER_SCREEN = "uScreenSize"
        const val WATER_NEAR_FAR = "uNearFar"
        const val WATER_SSR_STEPS = "uSsrSteps"
        const val WATER_SCENE_COLOR = "uSceneColor"
        const val WATER_SCENE_DEPTH = "uSceneDepth"
        const val WATER_NORMAL_A = "normalA"
        const val WATER_NORMAL_B = "normalB"
        const val WATER_FOAM = "foam"

        const val OCEAN_RING = "uOceanRing"
        const val OCEAN_CAMERA = "uOceanCamera"
        const val OCEAN_SEA_LEVEL = "uSeaLevel"
        const val OCEAN_SKIRT = "uOceanSkirt"
        const val OCEAN_MASK = "uOceanMask"
        const val OCEAN_MASK_AREA = "uOceanMaskArea"
        const val OCEAN_SHOALING = "uOceanShoaling"
        const val OCEAN_BREAK_DEPTH = "uOceanBreakDepth"
        const val OCEAN_CUT_COUNT = "uOceanCutCount"
        val OCEAN_CUT_A = Array(8) { "uOceanCutA[$it]" }
        val OCEAN_CUT_B = Array(8) { "uOceanCutB[$it]" }

        const val TERRAIN_CORNER = "uTerrainCorner"
        const val TERRAIN_SPACING = "uTerrainSpacing"
        const val TERRAIN_SKIRT_DROP = "uSkirtDrop"
        const val TERRAIN_BASE = "uTerrainBase"

        const val TERRAIN_SPLAT_LAYER = "uSplatLayer"
        const val TERRAIN_CHUNK_QUADS = "uChunkQuads"
        const val TERRAIN_SPLAT_0 = "uSplat0"
        const val TERRAIN_SPLAT_1 = "uSplat1"
        const val TERRAIN_ALBEDO = "uLayerAlbedo"
        const val TERRAIN_NORMAL = "uLayerNormal"
        const val TERRAIN_ORM = "uLayerOrm"
        const val TERRAIN_TILING_A = "uLayerTilingA"
        const val TERRAIN_TILING_B = "uLayerTilingB"
        const val TERRAIN_TRIPLANAR_A = "uLayerTriplanarA"
        const val TERRAIN_TRIPLANAR_B = "uLayerTriplanarB"
        const val TERRAIN_BIOME_DEBUG = "uBiomeDebug"
        /** 1 = macro-coloured tile, 2 = tile without macro yet, 0 = detail chunk. */
        const val TERRAIN_FAR_TILE = "uFarTile"
        const val TERRAIN_MACRO = "uMacro"
        /** World metres. */
        const val TERRAIN_MACRO_AREA = "uMacroArea"
        /** Separate uniforms, not an array, so every backend maps them the same. */
        val TERRAIN_BIOME_COLORS = Array(8) { "uBiomeColor$it" }
        /** 1 tints the terrain by each layer's surface colour. */
        const val TERRAIN_SURFACE_DEBUG = "uSurfaceDebug"
        /** (cover 0..1, height scale m, snow layer or -1, 0). */
        const val TERRAIN_SNOW = "uSnowCover"
        val TERRAIN_SURFACE_COLORS = Array(8) { "uSurfaceColor$it" }
        /** Window: (min x, min z, side m, max depth m); side 0 = none. */
        const val TERRAIN_TRAIL_FIELD = "uTrailField"
        const val TERRAIN_TRAIL_WINDOW = "uTrailWindow"
        const val TERRAIN_TRAIL_DISPLACE = "uTrailDisplace"
        const val TERRAIN_TRAIL_PATCH_MODE = "uTrailPatchMode"
        const val TERRAIN_TRAIL_PATCH = "uTrailPatch"
        /** (0, 0, 0, 0) when the surface debug view is off. */
        const val SURFACE_TINT = "uSurfaceTint"

        /** After the IBL units. */
        const val WATER_SCENE_COLOR_UNIT = 10
        const val WATER_SCENE_DEPTH_UNIT = 11
        const val WATER_NORMAL_A_UNIT = 12
        const val WATER_NORMAL_B_UNIT = 13
        const val WATER_FOAM_UNIT = 14
        const val OCEAN_MASK_UNIT = 15
    }
}
