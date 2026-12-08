package com.pafoid.skate.engine.assets.defaults

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.audio.SurfaceSounds
import com.pafoid.skate.engine.audio.SwimSounds
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.ecs.components.AppearanceComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.WaterComponent
import com.pafoid.skate.engine.ecs.components.WaterMaterials
import com.pafoid.skate.engine.render.vegetation.FoliageType
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * The engine default assets (AST-26 §4.2), referenced as `engine:<logical path>` (`engine:Models/cube.obj`). The
 * logical path is the file's path under the engine repo's `assets/` folder, which uses the project's typed layout, so
 * a copied default lands at `Assets/<logical path>` in a project. There is no `EngineDefaults` folder anywhere.
 *
 * A reference resolves (see [EngineDefaultResolver]) to a project copy whose `.meta` names it in [META_SOURCE] (an
 * override), else to `<engine root>/assets/<logical path>`, else to the classpath copy ([classpathResource]). In an
 * exported game the pack holds the entry under the reference itself.
 */
object EngineDefaults {
    const val PREFIX = "engine:"

    /** The engine repo folder holding the defaults, relative to the engine root (the editor's working directory). */
    const val REPO_ASSETS_DIR = "assets"

    /** `.meta` settings keys of a project copy (AST-26 §4.5): its logical path and the engine file's hash at copy time. */
    const val META_SOURCE = "engine.source"
    const val META_SHA256 = "engine.sha256"

    object Models {
        const val CUBE = "engine:Models/cube.obj"
        const val SPHERE = "engine:Models/sphere.obj"
        const val CYLINDER = "engine:Models/cylinder.obj"
        const val RAIL = "engine:Models/rail.obj"
        const val LEDGE = "engine:Models/ledge.obj"
        const val KICKER = "engine:Models/kicker.obj"
        const val MANUAL_PAD = "engine:Models/manual_pad.obj"
        const val BANK = "engine:Models/bank.obj"
        const val QUARTER_PIPE = "engine:Models/quarter_pipe.obj"
        const val HUBBA = "engine:Models/hubba.obj"
        const val GRIND_BOX = "engine:Models/grind_box.obj"
        const val FUNBOX = "engine:Models/funbox.obj"
        const val HANDRAIL = "engine:Models/handrail.obj"
        const val KINKED_RAIL = "engine:Models/kinked_rail.obj"
        const val STAIRS_3 = "engine:Models/stairs_3.obj"
        const val STAIRS_5 = "engine:Models/stairs_5.obj"
        const val EURO_GAP = "engine:Models/euro_gap.obj"
        const val HALF_PIPE = "engine:Models/half_pipe.obj"
        const val BOWL = "engine:Models/bowl.obj"
        const val BENCH = "engine:Models/bench.obj"
        const val SPAWN_MARKER = "engine:Models/spawn_marker.obj"
        const val SKATEBOARD = "engine:Models/skateboard.obj"
        const val JAMES = "engine:Models/james.glb"
        /** A skinned jacket on the james rig (GPL-28, `tools/scripts/skate_jacket.py`). */
        const val SKATE_JACKET = "engine:Models/skate_jacket.glb"

        val ALL = listOf(
            CUBE, SPHERE, CYLINDER, RAIL, LEDGE, KICKER, MANUAL_PAD, BANK, QUARTER_PIPE, HUBBA, GRIND_BOX, FUNBOX,
            HANDRAIL, KINKED_RAIL, STAIRS_3, STAIRS_5, EURO_GAP, HALF_PIPE, BOWL, BENCH, SPAWN_MARKER, SKATEBOARD, JAMES,
            SKATE_JACKET,
        )
    }

    /** The skater's clips (Mixamo, for [Models.JAMES]). */
    object Animations {
        const val IDLE_0 = "engine:Animations/idle_0.fbx"
        const val IDLE_1 = "engine:Animations/idle_1.fbx"
        const val IDLE_PHONE = "engine:Animations/idle phone.fbx"
        const val JUMP = "engine:Animations/jump.fbx"
        const val FALLING = "engine:Animations/falling to roll.fbx"
        const val FALLING_IDLE = "engine:Animations/falling idle.fbx"
        const val LANDING = "engine:Animations/hard landing.fbx"
        const val WALKING = "engine:Animations/walking.fbx"
        const val RUNNING = "engine:Animations/running.fbx"
        const val LEFT_TURN = "engine:Animations/left turn.fbx"
        const val LEFT_TURN_90 = "engine:Animations/left turn 90.fbx"
        const val LEFT_STRAFE = "engine:Animations/left strafe.fbx"
        const val LEFT_STRAFE_WALKING = "engine:Animations/left strafe walking.fbx"
        const val RIGHT_TURN = "engine:Animations/right turn.fbx"
        const val RIGHT_TURN_90 = "engine:Animations/right turn 90.fbx"
        const val RIGHT_STRAFE = "engine:Animations/right strafe.fbx"
        const val RIGHT_STRAFE_WALKING = "engine:Animations/right strafe walking.fbx"
        const val SKATE_RIDING = "engine:Animations/skate riding.fbx"

        /** The skater's animator controller (GPL-26); also in the jar as `/configs/skater.controller.json`. */
        const val SKATER_CONTROLLER = "engine:Animations/skater.controller.json"

        val ALL = listOf(
            IDLE_0, IDLE_1, IDLE_PHONE, JUMP, FALLING, FALLING_IDLE, LANDING, WALKING, RUNNING, LEFT_TURN, LEFT_TURN_90,
            LEFT_STRAFE, LEFT_STRAFE_WALKING, RIGHT_TURN, RIGHT_TURN_90, RIGHT_STRAFE, RIGHT_STRAFE_WALKING, SKATE_RIDING,
        )

        /** Animator controllers (not clips). */
        val CONTROLLERS = listOf(SKATER_CONTROLLER)
    }

    /** Data files (GPL-26): character configs, edited in the editor's Properties window. */
    /**
     * The skate demo's bundled items (GPL-24e, GPL-28): a hat and glasses on engine placeholder meshes, and a jacket. Engine files, so a
     * pack holds them and the models they name whenever a scene equips or carries items (AST-42).
     */
    object Items {
        const val HAT = "engine:Items/skate/hat.item.json"
        const val GLASSES = "engine:Items/skate/glasses.item.json"
        /** A skinned jacket (GPL-28), its colour set by a material override. */
        const val JACKET = "engine:Items/skate/jacket.item.json"

        val ALL = listOf(HAT, GLASSES, JACKET)
    }

    /**
     * The bundled tattoo (GPL-28): a star on the James skater's cheek (`Ch06_body` UVs), with its texture
     * (`tools/scripts/tattoo_star.py`). Engine files, packed whenever a scene has an Appearance component (AST-42).
     */
    object Tattoos {
        const val STAR = "engine:Data/Tattoos/star.tattoo.json"
        const val STAR_TEXTURE = "engine:Textures/tattoo_star.png"

        val ALL = listOf(STAR, STAR_TEXTURE)
    }

    /**
     * Bundled OpenStreetMap snapshots for the city generator (AST-53), under ODbL (`assets/Data/Osm/LICENSE.txt`).
     * Not in [CATALOG]: they are read from the engine, never copied into projects or packed.
     */
    object Osm {
        const val BARCELONA_MACBA = "engine:Data/Osm/barcelona_macba.osm.json"
    }

    /**
     * Bundled vegetation (AST-65, REN-29 §10): low-poly trees and a bush generated by `tools/scripts/foliage_models.py`,
     * CC0 (`assets/Models/Foliage/LICENSE.txt`), and the `.skfoliage` types that use them.
     */
    object Foliage {
        const val TREE_ROUND_LOD0 = "engine:Models/Foliage/tree_round_lod0.glb"
        const val TREE_ROUND_LOD1 = "engine:Models/Foliage/tree_round_lod1.glb"
        const val TREE_PINE_LOD0 = "engine:Models/Foliage/tree_pine_lod0.glb"
        const val TREE_PINE_LOD1 = "engine:Models/Foliage/tree_pine_lod1.glb"
        const val BUSH_MODEL = "engine:Models/Foliage/bush.glb"

        const val TREE_ROUND = "engine:Data/Foliage/tree_round.skfoliage"
        const val TREE_PINE = "engine:Data/Foliage/tree_pine.skfoliage"
        const val BUSH = "engine:Data/Foliage/bush.skfoliage"

        val MODELS = listOf(TREE_ROUND_LOD0, TREE_ROUND_LOD1, TREE_PINE_LOD0, TREE_PINE_LOD1, BUSH_MODEL)
        val TYPES = listOf(TREE_ROUND, TREE_PINE, BUSH)
        val ALL = MODELS + TYPES
    }

    object Data {
        /** The skater's controller tuning (`SkateControllerConfig`); also in the jar as `/configs/skater.character.json`. */
        const val SKATER_CHARACTER = "engine:Data/skater.character.json"

        val ALL = listOf(SKATER_CHARACTER)
    }

    /**
     * Engine default materials (REN-43). [ROCK] is the grey rock of the default terrain scatter rules until real CC0
     * rock models are bundled (`BiomePresets.ROCK_MATERIAL`).
     */
    object Materials {
        const val ROCK = "engine:Materials/rock.skmat"

        val ALL = listOf(ROCK)
    }

    object Textures {
        const val ASPHALT = "engine:Textures/asphalt.png"
        const val CONCRETE_SIMPLE = "engine:Textures/concrete_simple.png"
        const val METAL = "engine:Textures/metal.png"
        const val WOOD_BROWN = "engine:Textures/wood_brown.png"
        const val WOOD_LIGHT = "engine:Textures/wood_light.png"
        const val WOOD_TAN = "engine:Textures/wood_tan.png"
        const val WOOD_DARK = "engine:Textures/wood_dark.png"
        const val SKY_HDRI = "engine:Textures/sky_hdri.png"
        /** The default project and window icon; also on the classpath (`/app_icon.png`). */
        const val APP_ICON = "engine:Textures/app_icon.png"
        /** The default splash an exported game shows at start (AST-29); a project's `splashPath` replaces it. */
        const val SPLASH_SCREEN = "engine:Textures/splash_screen.png"

        val ALL = listOf(ASPHALT, CONCRETE_SIMPLE, METAL, WOOD_BROWN, WOOD_LIGHT, WOOD_TAN, WOOD_DARK, SKY_HDRI, APP_ICON, SPLASH_SCREEN)
    }

    /** Default fonts (GUI-25): Victor Mono (SIL OFL 1.1), shipped with its licence text. Pick it as a text's `fontPath`. */
    object Fonts {
        const val VICTOR_MONO = "engine:Fonts/VictorMono-Regular.ttf"
        const val VICTOR_MONO_LICENSE = "engine:Fonts/VictorMono-OFL.txt"

        val ALL = listOf(VICTOR_MONO, VICTOR_MONO_LICENSE)
    }

    object Sounds {
        /** Background music for the default MainScene (by the project author). */
        const val MUSIC = "engine:Sounds/Music/aquarela do brasil.mp3"

        /** Water ambience and splashes (AUD-01), played by `AudioSystem` for every `WaterComponent`. */
        val WATER: List<String> = listOf(WaterAudio.DEFAULT_AMBIENCE) + WaterAudio.DEFAULT_SPLASHES

        /** Placeholder footstep, roll, land and slide clips of the built-in surfaces (AUD-19, REN-44 §6). */
        val SURFACES: List<String> = SurfaceSounds.ALL_PLACEHOLDERS

        /** Swim strokes, underwater ambience, gasps and heartbeat (AUD-23), played for every `SwimComponent`. */
        val SWIM: List<String> = SwimSounds.ALL

        val ALL = listOf(MUSIC) + WATER + SURFACES + SWIM
    }

    /**
     * `engine:` references that resolve in code and have no file (AST-37): the water material presets
     * (`WaterMaterials.ALL`, read from `WaterSchema.BUILT_IN`) and the built-in grass
     * ([FoliageType.DEFAULT_GRASS_ID], REN-38). Nothing is packed for them and the exported game resolves them the
     * same way.
     */
    val BUILT_IN: Set<String> = WaterMaterials.ALL.toSet() + FoliageType.DEFAULT_GRASS_ID

    fun isBuiltIn(reference: String): Boolean = reference in BUILT_IN

    /**
     * Engine defaults a component uses at run time without naming them in the scene (AST-37), keyed by the
     * component's serialized type: a packed scene or prefab with that component brings them into the pack.
     */
    val IMPLIED_BY_COMPONENT: Map<String, List<String>> = mapOf(
        WaterComponent::class.qualifiedName!! to Sounds.WATER,
        SwimComponent::class.qualifiedName!! to Sounds.SWIM,
        EquipmentComponent::class.qualifiedName!! to Items.ALL,
        InventoryComponent::class.qualifiedName!! to Items.ALL,
        AppearanceComponent::class.qualifiedName!! to Tattoos.ALL,
    )

    /**
     * Engine shaders (AST-26 §5.1). The **basic** ones are copied into every project's `Assets/Shaders/` in both copy
     * modes and can be overridden; the **internal** ones only live in the jar and are not in the catalog. Include-only
     * files (`fog`, `lighting` from REN-34) are basic too: overriding one changes every shader that includes it.
     */
    object Shaders {
        // Basic: copied into every project, overridable (REN-31)
        const val DEFAULT_3D = "engine:Shaders/shader_3d_default.glsl"
        const val TEXTURE_3D = "engine:Shaders/shader_3d_texture.glsl"
        const val BATCH_2D = "engine:Shaders/shader_2d_batch.glsl"
        const val SHADOW = "engine:Shaders/shadow.glsl"
        const val SKYBOX = "engine:Shaders/skybox.glsl"
        const val SKY_DOME = "engine:Shaders/skydome.glsl"
        const val PARTICLES = "engine:Shaders/particles.glsl"
        const val FOG = "engine:Shaders/fog.glsl"
        /** Shared scene lighting include (REN-28 task 1). */
        const val LIGHTING = "engine:Shaders/lighting.glsl"
        /** Shared wind include (REN-29 §5.2): WIND variants of the mesh, shadow and picking shaders, and water. */
        const val WIND = "engine:Shaders/wind.glsl"
        /** Gerstner waves include (REN-29 §6.1), mirrored by `WaterWaves`. */
        const val WATER_WAVES = "engine:Shaders/water_waves.glsl"
        /** Water surface (REN-29 §6.3): refraction, absorption, IBL + SSR reflections, foam; PICKING variant for ids. */
        const val WATER = "engine:Shaders/water.glsl"
        /** Terrain chunks (REN-28 §4.2); PICKING and DEPTH_ONLY variants for picking and shadows. */
        const val TERRAIN = "engine:Shaders/terrain.glsl"
        const val POST_BLOOM = "engine:Shaders/post_bloom.glsl"
        const val POST_TONEMAP = "engine:Shaders/post_tonemap.glsl"
        const val POST_GAMMA = "engine:Shaders/post_gamma.glsl"
        const val POST_FXAA = "engine:Shaders/post_fxaa.glsl"
        const val POST_SSAO = "engine:Shaders/post_ssao.glsl"

        // Internal: only in the jar, never copied or overridden
        const val EDITOR_GRID = "engine:Shaders/editor_grid.glsl"
        const val PICKING = "engine:Shaders/picking.glsl"
        const val PICKING_3D = "engine:Shaders/shader_3d_picking.glsl"
        const val DEBUG_LINES_2D = "engine:Shaders/debugLine2D.glsl"
        const val SPLASH = "engine:Shaders/splash.glsl"
        const val IBL_CAPTURE = "engine:Shaders/ibl_capture.glsl"
        /** REN-32: bakes tattoo layers into a per-character texture ([com.pafoid.skate.engine.render.material.TextureCompositor]). */
        const val TEXTURE_COMPOSITE = "engine:Shaders/texture_composite.glsl"
        /** Editor selection outline (REN-58): the silhouette mask, then the fixed-pixel-width outline over the image. */
        const val SELECTION_MASK = "engine:Shaders/selection_mask.glsl"
        const val SELECTION_OUTLINE = "engine:Shaders/selection_outline.glsl"
        /** REN-38 (REN-29 §4.3): foliage impostor atlases ([com.pafoid.skate.engine.render.vegetation.ImpostorBaker]). */
        const val IMPOSTOR_BAKE = "engine:Shaders/impostor_bake.glsl"

        val BASIC = listOf(
            DEFAULT_3D, TEXTURE_3D, BATCH_2D, SHADOW, SKYBOX, SKY_DOME, PARTICLES, FOG, LIGHTING, WIND, WATER_WAVES, WATER, TERRAIN,
            POST_BLOOM, POST_TONEMAP, POST_GAMMA, POST_FXAA, POST_SSAO,
        )

        val INTERNAL = listOf(EDITOR_GRID, PICKING, PICKING_3D, DEBUG_LINES_2D, SPLASH, IBL_CAPTURE, TEXTURE_COMPOSITE, SELECTION_MASK, SELECTION_OUTLINE, IMPOSTOR_BAKE)
    }

    /** Every engine default a project can copy or reference, in copy order. */
    val CATALOG: List<String> =
        Models.ALL + Foliage.ALL + Animations.ALL + Animations.CONTROLLERS + Data.ALL + Materials.ALL + Textures.ALL + Fonts.ALL + Sounds.ALL + Shaders.BASIC

    /**
     * Defaults every new project gets a copy of, in both copy modes: the basic shaders (AST-26 §5.1), the skater
     * configs, which users edit in the editor (GPL-26), and the default fonts (GUI-25).
     */
    val ALWAYS_COPIED: List<String> = Shaders.BASIC + Data.ALL + Animations.CONTROLLERS + Fonts.ALL

    fun isReference(path: String?): Boolean = path != null && path.startsWith(PREFIX)

    /**
     * The logical path of [reference] (`Models/cube.obj`), or null when it is not a well-formed engine reference:
     * the `engine:` prefix, then a relative `/`-separated path with no `..`, no backslash and no drive.
     */
    fun logicalPath(reference: String): String? {
        if (!isReference(reference)) return null
        val logical = reference.removePrefix(PREFIX)
        if (logical.isBlank() || logical.startsWith("/") || '\\' in logical || ':' in logical) return null
        if (logical.split('/').any { it.isEmpty() || it == "." || it == ".." }) return null
        return logical
    }

    fun reference(logicalPath: String): String = PREFIX + logicalPath.replace('\\', '/').trimStart('/')

    fun isBasicShader(reference: String): Boolean = reference in Shaders.BASIC

    /** The jar resource holding a copy of [logicalPath] (shaders, the skater configs and the app icon), or null. */
    fun classpathResource(logicalPath: String): String? = when {
        logicalPath.startsWith("Shaders/") -> "/shaders/" + logicalPath.removePrefix("Shaders/")
        // GPL-26: build.gradle.kts copies these into the jar under /configs/.
        logicalPath.startsWith("Data/") && logicalPath.endsWith(".character.json") -> "/configs/" + logicalPath.substringAfterLast('/')
        logicalPath.startsWith("Animations/") && logicalPath.endsWith(".controller.json") -> "/configs/" + logicalPath.substringAfterLast('/')
        logicalPath == Textures.APP_ICON.removePrefix(PREFIX) -> "/app_icon.png"
        else -> null
    }

    /**
     * A GUID derived from the reference (name-based UUID), so GUID-based APIs accept engine defaults whether they are
     * copied or not (AST-26 §4.2). Stable across runs and machines.
     */
    fun idOf(reference: String): AssetId =
        AssetId(UUID.nameUUIDFromBytes(reference.toByteArray(StandardCharsets.UTF_8)).toString().replace("-", ""))

    private val byId: Map<AssetId, String> by lazy { (CATALOG + Shaders.INTERNAL).associateBy(::idOf) }

    /** The catalog reference with the derived GUID [id], or null. */
    fun referenceOf(id: AssetId): String? = byId[id]
}
