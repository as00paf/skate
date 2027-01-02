package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.MaterialType
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.DayNightCycleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.EquipmentComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.GridLines
import com.pafoid.skate.engine.ecs.components.InteractableComponent
import com.pafoid.skate.engine.ecs.components.PickupComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.interaction.Interaction
import com.pafoid.skate.engine.gameplay.items.ItemStack
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.gameplay.skate.input.SkateActions
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.ui.InventoryScreen
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.templates.warehouse.Warehouse
import com.pafoid.skate.templates.warehouse.WarehouseFiles
import org.joml.Vector3f
import org.joml.Vector3fc
import java.io.File

object SkateGameTemplate : ProjectTemplate {
    const val ID = "skate-game"
    const val SCENE_NAME = "MainScene"
    const val SKATER_NAME = "Skater"
    const val JACKET_SLOT = "TORSO"
    private const val HAT_X = 2.9f
    private const val GLASSES_X = 1.9f
    private const val PICKUP_Z = 2f
    private const val HAT_SCALE = 2.2f
    private const val GLASSES_SCALE = 2.6f
    private val STAND_HALF: Vector3fc = Vector3f(0.85f, 0.25f, 0.3f)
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
            InstructionLine(
                "gamepad", emptyList(), "with a gamepad:", "à la manette :", "On the board", "Sur la planche",
            ),
            InstructionLine(
                "push", listOf(SkateActions.PUSH_LEFT, SkateActions.PUSH),
                "push with the left / right foot (hold)", "pousser du pied gauche / droit (maintenir)",
            ),
            InstructionLine("steer", listOf(SkateActions.STEER), "steer", "tourner"),
            InstructionLine("brake", listOf(SkateActions.BRAKE), "brake, leave a grind", "freiner, quitter un grind"),
            InstructionLine("ollie", listOf(SkateActions.OLLIE), "ollie", "ollie"),
            stickLine("kickflip", "down, then up-right", "kickflip", "en bas, puis en haut à droite", "kickflip"),
            stickLine("heelflip", "down, then up-left", "heelflip", "en bas, puis en haut à gauche", "heelflip"),
            stickLine(
                "shoveit", "down, then around to a side", "shove-it", "en bas, puis en rond vers un côté", "shove-it",
            ),
            InstructionLine(
                "manual", listOf(SkateActions.MANUAL), "manual (hold and balance)", "manual (maintenir en équilibre)",
            ),
            InstructionLine(
                "grab", listOf(SkateActions.GRAB_LEFT, SkateActions.GRAB_RIGHT),
                "in the air: grab with the left / right hand (let go to land)",
                "en l'air : attraper de la main gauche / droite (lâcher pour atterrir)",
            ),
            InstructionLine(
                "pickup", listOf(Interaction.ACTION),
                "pick up the hat or glasses (on the stand at the start)",
                "ramasser chapeau ou lunettes (sur le socle au départ)",
            ),
            InstructionLine(
                "wear", listOf(InventoryScreen.ACTION),
                "inventory: choose the hat, then Head, to wear it",
                "inventaire : choisir le chapeau, puis Tête, pour le mettre",
            ),
        ),
        scale = 0.8f,
    )

    private fun stickLine(id: String, moveEn: String, en: String, moveFr: String, fr: String) =
        InstructionLine(id, emptyList(), en, fr, "Right Stick $moveEn", "Stick droit $moveFr")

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
        val toFind = if (park.isEmpty()) emptyList() else pickups()
        (park + props + toFind).forEach { scene.addChild(it) }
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
        return listOf(
            at(PrefabType.SPAWN_POINT, 0f, 0f),
            at(PrefabType.BENCH, -5f, -2f).also { it.name = "Bench" },
            at(PrefabType.CRATE, 6f, -1f).also { it.name = "Crate" },
            at(PrefabType.BARREL, 7.2f, -1.5f).also { it.name = "Barrel" },
            stand(),
        )
    }

    private fun stand(): GameObject {
        val wood = Material(Texture(filePath = MaterialType.WOOD_LIGHT.texturePath)).also {
            it.surface = MaterialType.WOOD_LIGHT.surface
        }
        return GameObject("PickupStand")
            .addComponent(Transform(Vector3f((HAT_X + GLASSES_X) / 2f, STAND_HALF.y(), PICKUP_Z), Vector3f(STAND_HALF)))
            .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), wood))
            .addComponent(RigidBody3D(0f, BodyType.Static))
            .addComponent(BoxCollider3D(Vector3f(1f)))
    }

    private fun pickups(): List<GameObject> {
        fun pickup(
            name: String, itemId: String, promptKey: String, model: String, at: Vector3f, scale: Float, yaw: Float,
        ) =
            GameObject(name)
                .addComponent(Transform(at, Vector3f(scale), Vector3f(0f, yaw, 0f)))
                .addComponent(RenderComponent(`3dModel`(model)))
                .addComponent(PickupComponent(itemId = itemId))
                .addComponent(InteractableComponent(actionId = Interaction.PICKUP, promptKey = promptKey))
        val top = STAND_HALF.y() * 2f
        return listOf(
            pickup(
                "Pickup_Hat", SkateItems.HAT, SkateHud.HAT_PROMPT, EngineDefaults.Models.SKATE_CAP,
                Vector3f(HAT_X, top + 0.075f * HAT_SCALE, PICKUP_Z), HAT_SCALE, yaw = 262f,
            ),
            pickup(
                "Pickup_Glasses", SkateItems.GLASSES, SkateHud.GLASSES_PROMPT, EngineDefaults.Models.SKATE_GLASSES,
                Vector3f(GLASSES_X, top + 0.0215f * GLASSES_SCALE, PICKUP_Z), GLASSES_SCALE, yaw = 200f,
            ),
        )
    }
}
