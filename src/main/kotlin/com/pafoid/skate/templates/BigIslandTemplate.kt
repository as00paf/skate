package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.bigIslandTerrain
import com.pafoid.skate.engine.ecs.components.focusTargetLookingAt
import com.pafoid.skate.game.prefabs.MaterialType
import com.pafoid.skate.game.prefabs.PrefabType
import org.joml.Vector3f

/**
 * The *Big Island* large-world sample (TLG-20, REN-28 task 22): a 4 km procedural island that streams around the
 * camera, with a flattened plateau holding a small skatepark. The camera flies freely in Play
 * ([FreeFlyCameraComponent]); with Shift it reaches [FLY_SPEED_FAST] m/s, the speed the streaming budgets are measured at.
 */
object BigIslandTemplate : ProjectTemplate {
    const val ID = "big-island"
    const val SCENE_NAME = "BigIsland"
    const val TERRAIN = "Island"
    const val CAMERA = "Camera"

    /** The plateau, in terrain-local metres (the terrain sits at the origin, so also world metres). */
    const val PLATEAU_X = 0f
    const val PLATEAU_Z = 400f
    const val PLATEAU_HEIGHT = 12f

    const val FLY_SPEED = 15f
    const val FLY_FAST_MULTIPLIER = 4f
    const val FLY_SPEED_FAST = FLY_SPEED * FLY_FAST_MULTIPLIER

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

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> = listOf(island(prefabs))

    override fun configure(project: Project) {
        project.description = "Large-world sample: a 4 km streamed island with a skatepark plateau"
    }

    /** Where the camera starts: 110 m from the plateau on its +Z side, 28 m above it, looking at the park. */
    fun startView() = focusTargetLookingAt("start", Vector3f(PLATEAU_X, PLATEAU_HEIGHT + 28f, PLATEAU_Z + 110f),
        Vector3f(PLATEAU_X, PLATEAU_HEIGHT, PLATEAU_Z))

    fun island(prefabs: PrefabsGenerator): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false))
            .addComponent(ScenePhysicsComponent())
        scene.children.add(SceneSun.create())
        val view = startView()
        scene.children.add(
            GameObject(CAMERA).addComponent(CameraComponent(isDefault = true))
                .addComponent(Transform(view.position, rotation = view.rotation))
                .addComponent(FreeFlyCameraComponent(speed = FLY_SPEED, fastMultiplier = FLY_FAST_MULTIPLIER))
        )
        scene.children.add(GameObject(TERRAIN).addComponent(Transform())
            .addComponent(bigIslandTerrain(PLATEAU_X, PLATEAU_Z, PLATEAU_HEIGHT)))
        PARK.forEachIndexed { i, (type, x, z) ->
            val material = if (type == PrefabType.RAIL) null else listOf(MaterialType.CONCRETE, MaterialType.WOOD_LIGHT)[i % 2]
            scene.children.add(prefabs.spawn(type, Vector3f(PLATEAU_X + x, PLATEAU_HEIGHT, PLATEAU_Z + z), material)
                .apply { name = "Park_${type.name.lowercase()}" })
        }
        return scene
    }
}
