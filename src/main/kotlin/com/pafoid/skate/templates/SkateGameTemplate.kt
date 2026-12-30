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
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.InventoryScreen
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.templates.warehouse.Warehouse
import com.pafoid.skate.templates.warehouse.WarehouseFiles
import org.joml.Vector3f
import java.io.File

object SkateGameTemplate : ProjectTemplate {
    const val ID = "skate-game"
    const val SCENE_NAME = "MainScene"
    private const val FLIP_INPUT = "{action:${SkateActions.FLIP}}"
    const val SKATER_NAME = "Skater"
    const val JACKET_SLOT = "TORSO"
    private val TO_FIND = setOf(SkateItems.HAT, SkateItems.GLASSES)

    override val id = ID
    override val category = TemplateCategory.GAME
    override val icon = Icons.USER
    override val sceneNames = listOf(SCENE_NAME)
    override val ownFiles get() = WarehouseFiles.paths + "Assets/Scripts/${SkateHud.SCRIPT_FILE}"
    override val pauseMenu = TemplatePauseMenu.SKATE

    override val screens = setOf(UiKind.PAUSE_MENU, UiKind.INVENTORY_SCREEN)

    override val instructions = TemplateInstructions(
        "Skate the park, land tricks, find the hat and glasses",
        "Ridez le park, plaquez des figures, trouvez le chapeau et les lunettes",
        listOf(
            InstructionLine("walk", listOf(CharacterActions.MOVE_Y, CharacterActions.MOVE_X), "walk", "marcher"),
            InstructionLine(
                "board", listOf(CharacterActions.TOGGLE_MOUNT),
                "get on or off the board", "monter sur la planche ou en descendre",
            ),
            InstructionLine(
                "recall", listOf(CharacterActions.RECALL_MOUNT),
                "call the board when it is far", "rappeler la planche quand elle est loin",
            ),
            InstructionLine("push", listOf(SkateActions.PUSH), "push (on the board)", "pousser (sur la planche)"),
            InstructionLine("steer", listOf(SkateActions.STEER), "steer", "tourner"),
            InstructionLine("brake", listOf(SkateActions.BRAKE), "brake", "freiner"),
            InstructionLine("ollie", listOf(SkateActions.OLLIE), "ollie", "ollie"),
            InstructionLine(
                "flip", listOf(SkateActions.FLIP), "flip trick (during an ollie)", "flip (pendant un ollie)",
                gamepad = InstructionLine.GamepadText("$FLIP_INPUT   flip trick", "$FLIP_INPUT   flip"),
            ),
            InstructionLine("manual", listOf(SkateActions.MANUAL), "manual (hold)", "manual (maintenir)"),
            InstructionLine(
                "pickup", listOf(Interaction.ACTION),
                "pick up the hat or glasses (small boxes at the start)",
                "ramasser chapeau ou lunettes (petites caisses au départ)",
            ),
            InstructionLine(
                "wear", listOf(InventoryScreen.ACTION),
                "inventory: choose the hat, then Head, to wear it",
                "inventaire : choisir le chapeau, puis Tête, pour le mettre",
            ),
        ),
        scale = 0.8f,
    )

    const val SCENARIOS = "skate"

    override fun writeFiles(ctx: TemplateContext) {
        TemplateScenarios.write(SCENARIOS, ctx.projectDir)
        WarehouseFiles.write(ctx.assetsDir)
        SkateHud.writeFiles(ctx.assetsDir)
    }

    override fun configure(project: Project) {
        if (project.splashPath.isBlank()) project.splashPath = EngineDefaults.Textures.SPLASH_SKATE
        project.includeVideoExport = true
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(ScenePhysicsComponent())
            .addComponent(GridLines())
            .addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI)))
            .addComponent(DayNightCycleComponent())
            .addComponent(ReplayComponent())
        val warehouse = Warehouse(ctx.assetsDir.absolutePath + File.separator)
        scene.addChild(warehouse.sun())
        SceneSun.addDefaults(scene)
        val park = prefabs.spawnDefaultsSync()
        dress(park)
        park.firstNotNullOfOrNull { it.getComponent<FollowCameraComponent>() }?.let(warehouse::keepCameraInside)
        val references = prefabs.referencesOnly()
        val props = if (park.isEmpty()) emptyList() else extras(references)
        warehouse.shelter(park + props)
        (park + props).forEach { scene.addChild(it) }
        scene.addChild(warehouse.hall())
        val benches = if (park.isEmpty()) emptyList() else warehouse.benches(references)
        scene.addChild(warehouse.yard().also { yard -> benches.forEach(yard::addChild) })
        warehouse.cameraSpots().forEach { scene.addChild(it) }
        scene.addChild(SkateHud.canvas())
        scene.addChild(SkateHud.controller(ctx.assetsDir))
        return listOf(scene)
    }

    private fun dress(objects: List<GameObject>) {
        val worn = objects.firstOrNull { it.name == SKATER_NAME }
            ?.getComponent<EquipmentComponent>()?.equipped ?: return
        worn[JACKET_SLOT] = ItemStack(SkateItems.JACKET, 1)
        worn.values.removeIf { it.itemId in TO_FIND }
    }

    internal fun extras(prefabs: PrefabsGenerator): List<GameObject> {
        fun at(type: PrefabType, x: Float, z: Float) = prefabs.spawn(type, Vector3f(x, 0f, z), null)
        fun pickup(name: String, itemId: String, promptKey: String, x: Float, z: Float) =
            at(PrefabType.CRATE, x, z).also {
                it.name = name
                it.getComponent<Transform>()?.scale?.set(0.4f)
                it.addComponent(PickupComponent(itemId = itemId))
                it.addComponent(InteractableComponent(actionId = Interaction.PICKUP, promptKey = promptKey))
            }
        return listOf(
            at(PrefabType.SPAWN_POINT, 0f, 0f),
            at(PrefabType.BENCH, -5f, -2f).also { it.name = "Bench" },
            at(PrefabType.CRATE, 6f, -1f).also { it.name = "Crate" },
            at(PrefabType.BARREL, 7.2f, -1.5f).also { it.name = "Barrel" },
            pickup("Pickup_Hat", SkateItems.HAT, SkateHud.HAT_PROMPT, -2f, 2f),
            pickup("Pickup_Glasses", SkateItems.GLASSES, SkateHud.GLASSES_PROMPT, 2f, 2f),
        )
    }
}
