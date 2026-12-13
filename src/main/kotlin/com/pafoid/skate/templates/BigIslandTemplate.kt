package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.OceanComponent
import com.pafoid.skate.engine.ecs.components.ShoreMask
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabStore
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.bigIslandTerrain
import com.pafoid.skate.engine.ecs.components.focusTargetLookingAt
import com.pafoid.skate.engine.ecs.prefab.PrefabService
import com.pafoid.skate.engine.terrain.ScatterRule
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.game.prefabs.PrefabType
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.PauseMenu
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File

/**
 * The *Big Island* large-world sample (TLG-20, REN-28 task 22): a 4 km procedural island that streams around the
 * camera, with a flattened plateau holding a small skatepark. The camera flies freely in Play
 * ([FreeFlyCameraComponent]); with Shift it reaches [FLY_SPEED_FAST] m/s, the speed the streaming budgets are measured at.
 * The environment switches on the streaming stats overlay (REN-67).
 *
 * Stateful props (TLG-20 slice 2, REN-68, AST-60): every biome scatters [CRATE_PREFAB] crates on flat ground at plateau
 * height. The `IslandController` script (`Assets/Scripts/bigisland.kts`) breaks (B) or throws (T) the crate under the
 * crosshair and saves (F6) or loads (F9) the game in slot [SAVE_SLOT]; destroyed crates stay gone across chunk unloads,
 * saves and loads.
 */
object BigIslandTemplate : ProjectTemplate {
    const val ID = "big-island"
    const val SCENE_NAME = "BigIsland"
    const val TERRAIN = "Island"
    const val CAMERA = "Camera"
    /**
     * TLG-52 (REN-39): the sea around the island, still surface at [SEA_LEVEL]. Its shore mask is Auto, so it floods
     * only low ground connected to the open sea (the shore follows the largest terrain, the island); inland ground below
     * sea level stays dry.
     */
    const val OCEAN = "Ocean"
    const val SEA_LEVEL = 0f
    /** The camera sees 4 km (REN-39), so the sea, the coast about 1.6 km from the plateau and the island's far side show. */
    const val FAR_PLANE = 4000f

    /** The plateau, in terrain-local metres (the terrain sits at the origin, so also world metres). */
    const val PLATEAU_X = 0f
    const val PLATEAU_Z = 400f
    const val PLATEAU_HEIGHT = 12f

    const val FLY_SPEED = 15f
    const val FLY_FAST_MULTIPLIER = 4f
    const val FLY_SPEED_FAST = FLY_SPEED * FLY_FAST_MULTIPLIER

    /** The breakable crate scattered on the plateau, and the scatter rule id prefix (one rule per biome). */
    const val CRATE = "BreakableCrate"
    const val CRATE_PREFAB_ID = "bigisland.crate"
    const val CRATE_PREFAB = "Assets/Prefabs/$CRATE.prefab"
    const val CRATE_RULE = "breakableCrates"
    const val CRATE_SIZE = 1f
    const val CRATES_PER_BIOME = 16

    const val CONTROLLER = "IslandController"
    const val SCRIPT_FILE = "bigisland.kts"
    const val SCRIPT_RESOURCE = "/templates/bigisland/bigisland.kts"
    const val SAVE_SLOT = "bigisland"
    const val STATUS_TEXT = "StatusText"
    const val MESSAGE_TEXT = "MessageText"

    /** Skatepark pieces on the plateau, at metres from its centre (all inside its 160 x 120 m flat top). */
    val PARK: List<Triple<PrefabType, Float, Float>> = listOf(
        Triple(PrefabType.KICKER, -12f, 0f),
        Triple(PrefabType.FUNBOX, 0f, 0f),
        Triple(PrefabType.GRIND_BOX, 12f, 0f),
        Triple(PrefabType.RAIL, -6f, -10f),
        Triple(PrefabType.MANUAL_PAD, 6f, -10f),
        Triple(PrefabType.QUARTER_PIPE, 0f, -22f),
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.SUN
    override val sceneNames = listOf(SCENE_NAME)
    // A free-flying camera and no sound: nothing to save, no volume.
    override val pauseMenu = TemplatePauseMenu(setOf(PauseMenu.RESTART, PauseMenu.LANGUAGE), setOf(FrameRateOption.OPTION_ID))
    override val ownFiles = listOf("Assets/Scripts/$SCRIPT_FILE", CRATE_PREFAB)

    private val strings = listOf(
        "bigisland.crosshair=+",
        "bigisland.aim.none=Aim at a crate on the plateau",
        "bigisland.aim.crate=Crate %s m away:  B break,  T throw",
        "bigisland.controls=W A S D fly,  E / Q up and down,  Shift fast,  right mouse look,  F6 save,  F9 load",
        "bigisland.broken=Crate broken",
        "bigisland.thrown=Crate thrown",
        "bigisland.saved=Game saved (F9 loads it)",
        "bigisland.loaded=Game loaded",
        "bigisland.nosave=No save yet: press F6 first",
    )

    override fun writeFiles(ctx: TemplateContext) {
        val scripts = File(ctx.assetsDir, "Scripts").also { it.mkdirs() }
        val input = BigIslandTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> File(scripts, SCRIPT_FILE).outputStream().use { source.copyTo(it) } }
        val serializer = Serializer(AssetPaths().apply { projectRoot = ctx.projectDir })
        PrefabStore(serializer).save(PrefabService(serializer).createAsset(CRATE_PREFAB_ID, crate()),
            File(ctx.projectDir, CRATE_PREFAB).also { it.parentFile.mkdirs() })
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(island(prefabs, File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    override fun configure(project: Project) {
        project.description = "Large-world sample: a 4 km streamed island with a skatepark plateau"
    }

    /** Where the camera starts: 110 m from the plateau on its +Z side, 28 m above it, looking at the park. */
    fun startView() = focusTargetLookingAt("start", Vector3f(PLATEAU_X, PLATEAU_HEIGHT + 28f, PLATEAU_Z + 110f),
        Vector3f(PLATEAU_X, PLATEAU_HEIGHT, PLATEAU_Z))

    /** The crate prefab's root: the ground point is its origin, a 1 m wooden cube sits on it. */
    fun crate(): GameObject = GameObject(CRATE).addComponent(Transform()).also { root ->
        root.addChild(GameObject("Box").addComponent(Transform(Vector3f(0f, CRATE_SIZE / 2f, 0f), Vector3f(CRATE_SIZE / 2f)))
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE),
                Material(baseColor = Vector4f(0.62f, 0.42f, 0.22f, 1f), roughnessFactor = 0.8f))))
    }

    /**
     * Crates on flat ground at plateau height (the plateau's top, rarely anywhere else on the island). One rule per
     * biome, so the crates show whichever biome the climate puts on the plateau.
     */
    fun crateRule(biome: Int) = ScatterRule(
        id = "$CRATE_RULE$biome", prefab = CRATE_PREFAB, densityPer100m2 = 0.4f,
        minHeight = PLATEAU_HEIGHT - 0.3f, maxHeight = PLATEAU_HEIGHT + 0.3f, maxSlope = 2f, minSpacing = 4f,
        avoidStamps = false, maxEntities = CRATES_PER_BIOME,
    )

    /** The island scene; [scriptPath] is the `bigisland.kts` file the controller runs (none in structure tests). */
    fun island(prefabs: PrefabsGenerator, scriptPath: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false,
            streamingStatsOverlay = true))
            .addComponent(ScenePhysicsComponent())
        scene.children.add(SceneSun.create())
        val view = startView()
        scene.children.add(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true, farPlane = FAR_PLANE))
                .addComponent(Transform(view.position, rotation = view.rotation))
                .addComponent(FreeFlyCameraComponent(speed = FLY_SPEED, fastMultiplier = FLY_FAST_MULTIPLIER))
        )
        val terrain = bigIslandTerrain(PLATEAU_X, PLATEAU_Z, PLATEAU_HEIGHT).apply {
            val withCrates = biomes.mapIndexed { i, biome -> biome.copy(scatter = biome.scatter + crateRule(i)) }
            biomes.clear()
            biomes.addAll(withCrates)
        }
        scene.children.add(GameObject(TERRAIN).addComponent(Transform()).addComponent(terrain))
        scene.children.add(GameObject(OCEAN).addComponent(Transform())
            .addComponent(OceanComponent(seaLevel = SEA_LEVEL, shoreMask = ShoreMask.AUTO)))
        PARK.forEachIndexed { i, (type, x, z) ->
            val material = if (type == PrefabType.RAIL) null else listOf(MaterialType.CONCRETE, MaterialType.WOOD_LIGHT)[i % 2]
            scene.children.add(prefabs.spawn(type, Vector3f(PLATEAU_X + x, PLATEAU_HEIGHT, PLATEAU_Z + z), material)
                .apply { name = "Park_${type.name.lowercase()}" })
        }
        scene.children.add(hud())
        if (scriptPath != null) scene.children.add(GameObject(CONTROLLER).addComponent(ScriptComponent(scriptPath)))
        return scene
    }

    private fun text(
        name: String, key: String, y: Float, size: Float, color: Vector4f = Vector4f(1f), anchorY: Float = 0f, visible: Boolean = true,
    ) = GameObject(name)
            .addComponent(UIElementComponent(visible = visible).placed(0.5f, anchorY, 0f, y, 1400f, size * 1.4f))
            .addComponent(UITextComponent(key, emptyList(), color, size, alignX = 0.5f))

    /** Crosshair at the screen centre, the aim status under it, a message line and the controls at the top. */
    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(text("Crosshair", "bigisland.crosshair", 0f, 40f, anchorY = 0.5f))
        it.addChild(text(STATUS_TEXT, "bigisland.aim.none", 50f, 30f, Vector4f(1f, 0.95f, 0.7f, 1f), anchorY = 0.5f))
        it.addChild(text(MESSAGE_TEXT, "bigisland.saved", 120f, 40f, Vector4f(0.5f, 1f, 0.6f, 1f), visible = false))
        it.addChild(text("Controls", "bigisland.controls", 40f, 26f, Vector4f(0.85f, 0.9f, 1f, 1f)))
    }
}
