package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.GridLines
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.templates.warehouse.Warehouse
import com.pafoid.skate.templates.warehouse.WarehouseFiles
import org.joml.Vector3f
import java.io.File

/** The skater prefab already carries the full skate kit (tricks, combos, foot IK, inventory, equipment). */
object SkateGameTemplate : ProjectTemplate {
    const val ID = "skate-game"
    const val SCENE_NAME = "MainScene"
    private const val PICKUP_PROMPT = "prompt.pickup"
    const val SKATER_NAME = "Skater"
    const val JACKET_SLOT = "TORSO"
    const val REPLAY_SECONDS = 60f

    override val id = ID
    override val category = TemplateCategory.GAME
    override val icon = Icons.USER
    override val sceneNames = listOf(SCENE_NAME)
    override val ownFiles get() = WarehouseFiles.paths
    override val pauseMenu = TemplatePauseMenu.SKATE

    /** The skater carries an inventory (B opens it). */
    override val screens = setOf(UiKind.PAUSE_MENU, UiKind.INVENTORY_SCREEN)

    override val instructions = TemplateInstructions(
        "Skate the park, land tricks, pick up the hat and glasses",
        "Ridez le park, plaquez des figures, prenez casquette et lunettes",
        listOf(
            InstructionLine("push", listOf(SkateActions.PUSH), "push", "pousser"),
            InstructionLine("steer", listOf(SkateActions.STEER), "steer", "tourner"),
            InstructionLine("brake", listOf(SkateActions.BRAKE), "brake", "freiner"),
            InstructionLine("ollie", listOf(SkateActions.OLLIE), "ollie", "ollie"),
            InstructionLine("flip", listOf(SkateActions.FLIP), "flip trick", "flip"),
            InstructionLine("manual", listOf(SkateActions.MANUAL), "manual", "manual"),
        ),
    )

    /** Its scenarios' resource folder ([TemplateScenarios]): one per skate feature of [SCENE_NAME]. */
    const val SCENARIOS = "skate"

    override fun writeFiles(ctx: TemplateContext) {
        TemplateScenarios.write(SCENARIOS, ctx.projectDir)
        WarehouseFiles.write(ctx.assetsDir)
    }

    /** The skate splash art; a splash image picked in the new-project wizard wins. */
    override fun configure(project: Project) {
        if (project.splashPath.isBlank()) project.splashPath = EngineDefaults.Textures.SPLASH_SKATE
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(ScenePhysicsComponent())
            .addComponent(GridLines())
            .addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI)))
            .addComponent(DayNightCycleComponent())
            .addComponent(ReplayComponent(seconds = REPLAY_SECONDS))
        val warehouse = Warehouse(ctx.assetsDir.absolutePath + File.separator)
        scene.addChild(warehouse.sun())
        SceneSun.addDefaults(scene)
        val park = prefabs.spawnDefaultsSync()
        wearJacket(park)
        park.firstNotNullOfOrNull { it.getComponent<FollowCameraComponent>() }?.let(warehouse::keepCameraInside)
        val references = prefabs.referencesOnly()
        val props = if (park.isEmpty()) emptyList() else extras(references)
        warehouse.shelter(park + props)
        (park + props).forEach { scene.addChild(it) }
        scene.addChild(warehouse.hall())
        val benches = if (park.isEmpty()) emptyList() else warehouse.benches(references)
        scene.addChild(warehouse.yard().also { yard -> benches.forEach(yard::addChild) })
        warehouse.cameraSpots().forEach { scene.addChild(it) }
        return listOf(scene)
    }

    /**
     * The clothing remap demo: the skater also wears the bundled skinned jacket. AppearanceSystem
     * remaps its joints onto the skater's skeleton by bone name and hides the body's torso under it.
     */
    internal fun wearJacket(objects: List<GameObject>) {
        objects.firstOrNull { it.name == SKATER_NAME }?.getComponent<EquipmentComponent>()
            ?.equipped?.put(JACKET_SLOT, ItemStack(SkateItems.JACKET, 1))
    }

    /** Placed clear of the park's obstacles. */
    internal fun extras(prefabs: PrefabsGenerator): List<GameObject> {
        fun at(type: PrefabType, x: Float, z: Float) = prefabs.spawn(type, Vector3f(x, 0f, z), null)
        fun pickup(name: String, itemId: String, x: Float, z: Float) = at(PrefabType.CRATE, x, z).also {
            it.name = name
            it.getComponent<Transform>()?.scale?.set(0.4f)
            it.addComponent(PickupComponent(itemId = itemId))
            it.addComponent(InteractableComponent(actionId = "pickup", promptKey = PICKUP_PROMPT))
        }
        return listOf(
            at(PrefabType.SPAWN_POINT, 0f, 0f),
            at(PrefabType.BENCH, -5f, -2f).also { it.name = "Bench" },
            at(PrefabType.CRATE, 6f, -1f).also { it.name = "Crate" },
            at(PrefabType.BARREL, 7.2f, -1.5f).also { it.name = "Barrel" },
            pickup("Pickup_Hat", SkateItems.HAT, -2f, 2f),
            pickup("Pickup_Glasses", SkateItems.GLASSES, 2f, 2f),
        )
    }
}
