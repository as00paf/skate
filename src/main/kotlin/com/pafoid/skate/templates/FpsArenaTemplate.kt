package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.ai.Factions
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.weapons.WeaponSlot
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

object FpsArenaTemplate : ProjectTemplate {
    const val ID = "fps"
    const val SCENE_NAME = "Arena"
    const val PLAYER = "Player"
    const val CAMERA = "Camera"
    const val CONTROLLER = "ArenaController"
    const val NAVIGATION = "Navigation"
    const val PEN = "Holding pen"
    const val SCRIPT_FILE = "arena.kts"
    const val SCRIPT_RESOURCE = "/templates/fps/arena.kts"
    const val FLOOR_NAME = "Floor"
    const val START_COVER = "Cover_6"

    const val FIRE_ACTION = "fps.fire"
    const val AIM_ACTION = "fps.aim"
    const val RESTART_ACTION = "fps.restart"
    const val RELOAD_ACTION = "fps.reload"
    const val NEXT_ACTION = "fps.next"
    const val RANGE_ACTION = "fps.range"
    const val SCENARIOS = "fps"

    const val RANDOM_SEED = 1_989_367_146L

    private const val KEY_T = 84
    private const val KEY_BACKSPACE = 259
    private const val MOVE_INPUT = "{action:${CharacterActions.MOVE_Y}} / {action:${CharacterActions.MOVE_X}}"
    private const val LOOK_INPUT = "{action:${CharacterActions.LOOK_X}} / {action:${CharacterActions.LOOK_Y}}"
    private const val NEXT_INPUT = "{action:$NEXT_ACTION}"

    const val WAITING_FACTION = Factions.PLAYER

    const val HALF = 15f
    const val WALL_HEIGHT = 7f
    const val WALL_THICKNESS = 0.5f
    const val PLATFORM_HEIGHT = 2.5f
    const val PEN_Y = -60f
    private const val PEN_X = 100f

    const val PLAYER_HEALTH = 100f
    const val PLAYER_RADIUS = 0.3f
    const val PLAYER_HEIGHT = 1.8f
    const val EYE_HEIGHT = 1.6f
    const val CHARACTER_MASS = 80f
    private const val CAMERA_SHARPNESS = 60f
    val START: Vector3f get() = Vector3f(0f, 0.05f, -12f)

    enum class EnemyKind(val label: String, val health: Float, val color: Vector4f) {
        RUSHER("Rusher", 50f, Vector4f(0.85f, 0.25f, 0.2f, 1f)),
        SHOOTER("Shooter", 75f, Vector4f(0.25f, 0.45f, 0.9f, 1f)),
    }

    val WAVES: List<List<EnemyKind>> = listOf(
        listOf(EnemyKind.RUSHER, EnemyKind.RUSHER, EnemyKind.SHOOTER),
        listOf(EnemyKind.RUSHER, EnemyKind.RUSHER, EnemyKind.RUSHER, EnemyKind.SHOOTER, EnemyKind.SHOOTER),
        List(4) { EnemyKind.RUSHER } + List(4) { EnemyKind.SHOOTER },
    )

    val SPAWNS: List<Vector3f> = listOf(
        Vector3f(-12f, 0f, 12f), Vector3f(12f, 0f, 12f), Vector3f(0f, PLATFORM_HEIGHT, 12f), Vector3f(-6f, 0f, 7f),
        Vector3f(6f, 0f, 7f), Vector3f(-13f, 0f, 1f), Vector3f(13f, 0f, 1f), Vector3f(0f, 0f, 7f),
    )

    fun enemyName(wave: Int, index: Int) = "Enemy_${wave}_$index"

    val RUSHER_PROFILE: AiProfile get() = AiProfile(
        sightRange = 40f, fieldOfView = 140f, reactionTime = 0.6f, memoryTime = 8f,
        preferredRange = 0f, aimError = 0f, fleeHealth = 0f, alertAllies = 20f, wanderRadius = 4f,
    )
    val SHOOTER_PROFILE: AiProfile get() = AiProfile(
        sightRange = 40f, fieldOfView = 120f, reactionTime = 0.9f, memoryTime = 8f,
        preferredRange = 12f, aimError = 5f, burstShots = 3, burstPause = 1.2f, strafe = true,
        fleeHealth = 0.25f, fleeTime = 3f, alertAllies = 20f, wanderRadius = 4f,
    )

    val START_WEAPONS = listOf(WeaponSamples.PISTOL, WeaponSamples.RIFLE)
    val START_AMMO = mapOf(WeaponSamples.AMMO_PISTOL to 36, WeaponSamples.AMMO_RIFLE to 90)

    val PICKUPS: List<PickupSpec> = listOf(
        PickupSpec(
            "Pickup_Shotgun", Vector3f(-11f, 0.3f, -2f),
            WeaponSamples.Offer(WeaponSamples.SHOTGUN, WeaponSamples.AMMO_SHELLS, 12),
        ),
        PickupSpec(
            "Pickup_Launcher", Vector3f(0f, PLATFORM_HEIGHT + 0.3f, 13f),
            WeaponSamples.Offer(WeaponSamples.LAUNCHER, WeaponSamples.AMMO_GRENADES, 4),
        ),
        PickupSpec(
            "Pickup_RifleAmmo", Vector3f(-6f, 0.3f, -8.5f),
            WeaponSamples.Offer(ammoItem = WeaponSamples.AMMO_RIFLE, ammoCount = 60),
        ),
        PickupSpec(
            "Pickup_PistolAmmo", Vector3f(6f, 0.3f, -8.5f),
            WeaponSamples.Offer(ammoItem = WeaponSamples.AMMO_PISTOL, ammoCount = 24),
        ),
        PickupSpec(
            "Pickup_Shells", Vector3f(13f, 0.3f, 6f),
            WeaponSamples.Offer(ammoItem = WeaponSamples.AMMO_SHELLS, ammoCount = 12),
        ),
        PickupSpec(
            "Pickup_Grenades", Vector3f(-13f, 0.3f, 6f),
            WeaponSamples.Offer(ammoItem = WeaponSamples.AMMO_GRENADES, ammoCount = 4),
        ),
        PickupSpec(
            "Pickup_Smg", Vector3f(-3f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.SMG, WeaponSamples.AMMO_PISTOL, 64),
        ),
        PickupSpec(
            "Pickup_Sniper", Vector3f(3f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.SNIPER, WeaponSamples.AMMO_RIFLE, 10),
        ),
        PickupSpec(
            "Pickup_Frag", Vector3f(-5f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.FRAG, WeaponSamples.AMMO_FRAG, 3),
        ),
        PickupSpec(
            "Pickup_Flash", Vector3f(5f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.FLASH, WeaponSamples.AMMO_FLASH, 3),
        ),
        PickupSpec(
            "Pickup_Smoke", Vector3f(-7f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.SMOKE, WeaponSamples.AMMO_SMOKE, 3),
        ),
        PickupSpec(
            "Pickup_Molotov", Vector3f(7f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.MOLOTOV, WeaponSamples.AMMO_MOLOTOV, 3),
        ),
        PickupSpec(
            "Pickup_Rocket", Vector3f(-9f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.ROCKET, WeaponSamples.AMMO_ROCKETS, 3),
        ),
        PickupSpec(
            "Pickup_C4", Vector3f(9f, 0.3f, -14f),
            WeaponSamples.Offer(WeaponSamples.C4, WeaponSamples.AMMO_C4, 3),
        ),
    )

    data class PickupSpec(val name: String, val at: Vector3f, val offer: WeaponSamples.Offer)

    fun rusherFists() = AttackComponent(AttackKind.MELEE, cooldown = 1f, damage = 10f, range = 1.6f, radius = 0.5f, height = 1.2f)
    fun shooterGun() = AttackComponent(AttackKind.RANGED, cooldown = 0.3f, damage = 5f, range = 22f, height = 1.45f)

    data class ArenaBox(
        val name: String,
        val center: Vector3f,
        val half: Vector3f,
        val color: Vector4f,
        val roll: Float = 0f,
        val surface: String = SurfaceTypes.CONCRETE.id,
    )

    private val FLOOR = Vector4f(0.42f, 0.44f, 0.48f, 1f)
    private val WALL = Vector4f(0.7f, 0.72f, 0.76f, 1f)
    private val COVER = Vector4f(0.55f, 0.56f, 0.6f, 1f)
    private val PLATFORM = Vector4f(0.4f, 0.55f, 0.45f, 1f)
    private val BRICK = Vector4f(0.55f, 0.27f, 0.2f, 1f)
    private val METAL = SurfaceTypes.METAL.id
    private val PEN_COLOR = Vector4f(0.2f, 0.2f, 0.22f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val RED = Vector4f(1f, 0.35f, 0.3f, 1f)

    private const val RAMP_RUN = 6f
    private const val RAMP_HALF_THICKNESS = 0.15f
    private const val COVER_HALF_HEIGHT = 0.55f
    private const val NAV_STEP = 0.25f

    val ARENA: List<ArenaBox> = buildList {
        val floor = HALF + WALL_THICKNESS
        add(ArenaBox(FLOOR_NAME, Vector3f(0f, -0.5f, 0f), Vector3f(floor, 0.5f, floor), FLOOR))
        val t = WALL_THICKNESS / 2f
        val h = WALL_HEIGHT / 2f
        add(ArenaBox("Wall_North", Vector3f(0f, h, HALF + t), Vector3f(HALF + 2 * t, h, t), WALL))
        add(ArenaBox("Wall_South", Vector3f(0f, h, -HALF - t), Vector3f(HALF + 2 * t, h, t), WALL))
        add(ArenaBox("Wall_East", Vector3f(HALF + t, h, 0f), Vector3f(t, h, HALF), WALL))
        add(ArenaBox("Wall_West", Vector3f(-HALF - t, h, 0f), Vector3f(t, h, HALF), WALL))
        val middle = Vector3f(0f, PLATFORM_HEIGHT / 2f, 12f)
        add(ArenaBox("Platform", middle, Vector3f(4f, middle.y, 3f), PLATFORM, surface = METAL))
        val angle = Math.toDegrees(atan2(PLATFORM_HEIGHT, RAMP_RUN).toDouble()).toFloat()
        val halfLength = sqrt(RAMP_RUN * RAMP_RUN + PLATFORM_HEIGHT * PLATFORM_HEIGHT) / 2f
        val y = PLATFORM_HEIGHT / 2f - RAMP_HALF_THICKNESS / cos(Math.toRadians(angle.toDouble())).toFloat()
        listOf("Ramp_West" to -1f, "Ramp_East" to 1f).forEach { (name, side) ->
            val at = Vector3f(side * (4f + RAMP_RUN / 2f), y, 12f)
            val half = Vector3f(halfLength, RAMP_HALF_THICKNESS, 1.5f)
            add(ArenaBox(name, at, half, PLATFORM, roll = -side * angle, surface = METAL))
        }
        add(ArenaBox("Cover_1", Vector3f(-8f, COVER_HALF_HEIGHT, -2f), Vector3f(1.5f, COVER_HALF_HEIGHT, 0.4f), COVER))
        add(ArenaBox("Cover_2", Vector3f(8f, COVER_HALF_HEIGHT, -2f), Vector3f(1.5f, COVER_HALF_HEIGHT, 0.4f), COVER))
        add(ArenaBox("Cover_3", Vector3f(-4f, COVER_HALF_HEIGHT, -8f), Vector3f(0.4f, COVER_HALF_HEIGHT, 1.5f), COVER))
        add(ArenaBox("Cover_4", Vector3f(4f, COVER_HALF_HEIGHT, -8f), Vector3f(0.4f, COVER_HALF_HEIGHT, 1.5f), COVER))
        add(ArenaBox("Cover_5", Vector3f(0f, COVER_HALF_HEIGHT, 3f), Vector3f(2f, COVER_HALF_HEIGHT, 0.4f), COVER))
        add(ArenaBox(START_COVER, Vector3f(0f, COVER_HALF_HEIGHT, -6f), Vector3f(1.3f, COVER_HALF_HEIGHT, 0.3f), COVER))
        add(ArenaBox("Block_1", Vector3f(-11f, 1f, -6f), Vector3f(1f, 1f, 1f), BRICK, surface = SurfaceTypes.BRICK.id))
        add(ArenaBox("Block_2", Vector3f(11f, 1f, -6f), Vector3f(1f, 1f, 1f), BRICK, surface = SurfaceTypes.BRICK.id))
        add(ArenaBox(PEN, Vector3f(PEN_X, PEN_Y - 0.5f, 0f), Vector3f(25f, 0.5f, 10f), PEN_COLOR))
    }

    private val strings = listOf(
        "fps.health=Health  %s",
        "fps.score=Score  %s",
        "fps.wave=Wave  %s / %s",
        "fps.enemies=Enemies left  %s",
        "fps.time=Time  %s",
        "fps.incoming=Wave %s incoming!",
        "fps.ready=Move or fire to start",
        "fps.fight=Wave %s: fight!",
        "fps.won=Arena cleared in %s!  Score %s.  {action:$RESTART_ACTION} to play again",
        "fps.lost=You fell on wave %s.  Score %s.  {action:$RESTART_ACTION} to try again",
    )

    private val stringsFr = listOf(
        "fps.health=Santé  %s",
        "fps.score=Score  %s",
        "fps.wave=Vague  %s / %s",
        "fps.enemies=Ennemis restants  %s",
        "fps.time=Temps  %s",
        "fps.incoming=La vague %s arrive !",
        "fps.ready=Bougez pour commencer",
        "fps.fight=Vague %s : combattez !",
        "fps.won=Arène nettoyée en %s !  Score %s.  {action:$RESTART_ACTION} pour rejouer",
        "fps.lost=Vous êtes tombé à la vague %s.  Score %s.  {action:$RESTART_ACTION} pour réessayer",
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.CROSSHAIRS
    override val sceneNames = listOf(SCENE_NAME, FpsRange.SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.ARCADE

    override val instructions = TemplateInstructions(
        "Survive three waves of enemies in the arena",
        "Survivez à trois vagues d'ennemis dans l'arène",
        listOf(
            InstructionLine("move", listOf(CharacterActions.MOVE_Y, CharacterActions.MOVE_X), "move", "se déplacer"),
            InstructionLine(
                "look", emptyList(), "look", "regarder", "Mouse", "Souris",
                InstructionLine.GamepadText("$LOOK_INPUT   look", "$LOOK_INPUT   regarder"),
            ),
            InstructionLine("fire", listOf(FIRE_ACTION), "fire", "tirer"),
            InstructionLine("aim", listOf(AIM_ACTION), "aim down sights (hold)", "viser avec l'arme (maintenir)"),
            InstructionLine("reload", listOf(RELOAD_ACTION), "reload", "recharger"),
            InstructionLine(
                "weapon", listOf(NEXT_ACTION),
                "next weapon (walk over a pickup to collect it)",
                "arme suivante (marchez sur un objet pour le ramasser)",
                gamepad = InstructionLine.GamepadText("$NEXT_INPUT   next weapon", "$NEXT_INPUT   arme suivante"),
            ),
            InstructionLine(
                "slots", WeaponSlot.entries.map { it.action },
                "rifles, pistol, launchers, throwables",
                "fusils, pistolet, lanceurs, objets à lancer",
                gamepad = InstructionLine.GamepadText(
                    "Walk over a weapon or ammo to pick it up",
                    "Marchez sur une arme ou des munitions pour les ramasser",
                ),
            ),
            InstructionLine(
                "run", listOf(CharacterActions.SPRINT), "run", "courir",
                gamepad = InstructionLine.GamepadText(
                    "$MOVE_INPUT   run (push it all the way)", "$MOVE_INPUT   courir (poussez-le à fond)",
                ),
            ),
            InstructionLine(
                "jump", listOf(CharacterActions.JUMP), "jump, vault, grab a ledge", "sauter, franchir, s'agripper",
            ),
            InstructionLine("restart", listOf(RESTART_ACTION), "restart", "recommencer"),
            InstructionLine(
                "range", listOf(RANGE_ACTION), "target range, every weapon", "stand de tir, toutes les armes",
            ),
        ),
        anchorX = 0f, anchorY = 0f, offsetX = 40f, offsetY = 160f, scale = 0.8f,
    )
    private val scripts = mapOf(
        SCRIPT_FILE to SCRIPT_RESOURCE, FpsRange.SCRIPT_FILE to "/templates/fps/${FpsRange.SCRIPT_FILE}",
    )

    override val ownFiles = scripts.keys.map { "Assets/Scripts/$it" } + ProjectActionSet.DEFAULT_PATH +
        WeaponSamples.OWNED_FILES + FpsArenaModels.PATHS + FpsRange.PREFABS

    override val inputActions = ProjectActionSet(
        actions = listOf(
            ProjectAction(
                id = FIRE_ACTION, name = "Fire", category = "FPS",
                defaults = listOf(
                    ActionBinding.MouseButton(0),
                    ActionBinding.GamepadAxis(GamepadConstants.AXIS_RIGHT_TRIGGER), ActionBinding.GamepadButton(GamepadConstants.BUTTON_RB),
                ),
            ),
            ProjectAction(
                id = AIM_ACTION, name = "Aim", category = "FPS",
                defaults = listOf(
                    ActionBinding.MouseButton(1), ActionBinding.GamepadAxis(GamepadConstants.AXIS_LEFT_TRIGGER),
                ),
            ),
            ProjectAction(
                id = RELOAD_ACTION, name = "Reload", category = "FPS",
                defaults = listOf(ActionBinding.Key(Keys.R), ActionBinding.GamepadButton(GamepadConstants.BUTTON_X)),
            ),
            ProjectAction(
                id = NEXT_ACTION, name = "Next weapon", category = "FPS",
                defaults = listOf(ActionBinding.Key(Keys.Q), ActionBinding.GamepadButton(GamepadConstants.BUTTON_LB)),
            ),
            ProjectAction(
                id = RESTART_ACTION, name = "Restart", category = "FPS",
                defaults = listOf(
                    ActionBinding.Key(KEY_BACKSPACE), ActionBinding.GamepadButton(GamepadConstants.BUTTON_Y),
                ),
            ),
            ProjectAction(
                id = RANGE_ACTION, name = "Target range", category = "FPS",
                defaults = listOf(ActionBinding.Key(KEY_T), ActionBinding.GamepadButton(GamepadConstants.BUTTON_BACK)),
            ),
        ),
    )

    override fun writeFiles(ctx: TemplateContext) {
        TemplateScenarios.write(SCENARIOS, ctx.projectDir)
        scripts.forEach { (name, resource) ->
            val script = File(ctx.assetsDir, "Scripts/$name").also { it.parentFile.mkdirs() }
            val source = checkNotNull(javaClass.getResourceAsStream(resource)) { "Missing resource $resource" }
            source.use { input -> script.outputStream().use(input::copyTo) }
        }
        FpsArenaModels.write(ctx.assetsDir)
        WeaponSamples.writeFiles(ctx.projectDir)
        val range = FpsRange(FpsArenaProps(ctx.assetsDir.absolutePath + File.separator))
        WeaponSamples.writePrefabs(ctx.projectDir, range.prefabs)
        TemplateStrings.write(ctx.assetsDir, FpsRange.STRINGS)
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
        File(ctx.assetsDir, Instructions.FR_STRINGS_FILE).appendText(stringsFr.joinToString("\n", postfix = "\n"))
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> {
        val assets = ctx.assetsDir.absolutePath + File.separator
        val scenes = listOf(arena(prefabs, assets, scripted = true), range(prefabs, assets))
        return scenes.onEach(::breakAlikeInEveryProject)
    }

    private fun breakAlikeInEveryProject(scene: Scene) = scene.children
        .filter { it.getComponent<DestructibleComponent>() != null }
        .forEach { it.guid = UUID.nameUUIDFromBytes("${scene.name}:${it.name}".toByteArray()).toString().replace("-", "") }

    override fun configure(project: Project) {
        project.randomSeed = RANDOM_SEED
        project.description =
            "First-person arena: survive three waves of Rushers and Shooters with guns, launchers and grenades, " +
            "and a target range to try them"
    }

    private fun material(color: Vector4f, surface: String = "") =
        Material(baseColor = Vector4f(color), roughnessFactor = 0.8f, surface = surface)

    internal fun solid(b: ArenaBox) = GameObject(b.name)
        .addComponent(Transform(Vector3f(b.center), Vector3f(b.half)).also { it.rotation.z = b.roll })
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material(b.color, b.surface)))
        .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    private fun player(at: Vector3f, weapons: List<String>, ammo: Map<String, Int>) = GameObject(PLAYER)
        .addComponent(Transform(at))
        .addComponent(CharacterBody3D(radius = PLAYER_RADIUS, height = PLAYER_HEIGHT - 2f * PLAYER_RADIUS, mass = CHARACTER_MASS))
        .addComponent(InputStateComponent(source = InputSource.LOCAL))
        .addComponent(PlayerController())
        .addComponent(GroundStateComponent())
        .addComponent(LocomotionComponent())
        .addComponent(TraversalComponent())
        .addComponent(HealthComponent(max = PLAYER_HEALTH))
        .let { WeaponSamples.arm(it, weapons, ammo) }
        .also {
            it.getComponent<WeaponHolderComponent>()?.apply {
                fireAction = FIRE_ACTION
                aimAction = AIM_ACTION
                reloadAction = RELOAD_ACTION
                nextAction = NEXT_ACTION
                eyeHeight = EYE_HEIGHT
            }
        }

    private fun enemy(prefabs: PrefabsGenerator, name: String, kind: EnemyKind, at: Vector3f): GameObject {
        val clips = listOf(EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE)
        val feet = Vector3f(at).add(0f, 0.05f, 0f)
        val walking = EngineDefaults.Animations.WALKING
        return prefabs.spawnAnimatedCharacter(name, feet, walking, clips, accent = kind.color).apply {
            getComponent<Transform>()?.rotation?.y = 180f
            getComponent<RenderComponent>()?.material = material(kind.color)
            getComponent<Animator>()?.controllerPath = HUMANOID_CONTROLLER
            addComponent(CharacterBody3D(radius = PLAYER_RADIUS, height = PLAYER_HEIGHT - 2f * PLAYER_RADIUS, mass = CHARACTER_MASS))
            addComponent(InputStateComponent(source = InputSource.AI))
            addComponent(PlayerController())
            addComponent(GroundStateComponent())
            addComponent(LocomotionComponent().apply { animations = animations + ("IDLE" to "idle_0") })
            addComponent(CharacterAnimationComponent())
            addComponent(NavAgentComponent(mode = NavAgentMode.CHARACTER, run = kind == EnemyKind.RUSHER,
                stoppingDistance = if (kind == EnemyKind.RUSHER) 1f else 0.5f))
            addComponent(HealthComponent(max = kind.health))
            addComponent(AiComponent(tuning = if (kind == EnemyKind.RUSHER) RUSHER_PROFILE else SHOOTER_PROFILE))
            addComponent(RagdollComponent())
            addChild(GameObject("${kind.label}Weapon").addComponent(Transform())
                .addComponent(if (kind == EnemyKind.RUSHER) rusherFists() else shooterGun()))
        }
    }

    private fun eyes() = FirstPersonCameraComponent(
        targetName = PLAYER, eyeHeight = EYE_HEIGHT, forwardOffset = 0.1f, pitch = 0f,
        followSharpness = CAMERA_SHARPNESS,
    )

    fun enemyStart(wave: Int, index: Int): Vector3f =
        if (wave == 1) {
            Vector3f(SPAWNS[index % SPAWNS.size])
        } else {
            Vector3f(PEN_X - 20f + 2.5f * index, PEN_Y, -6f + 4f * (wave - 2))
        }

    private fun text(name: String, key: String, args: List<String>, anchorX: Float, anchorY: Float, x: Float, y: Float, size: Float, color: Vector4f = Vector4f(1f)) =
        GameObject(name)
            .addComponent(UIElementComponent().placed(anchorX, anchorY, x, y, 1600f, size * 1.4f))
            .addComponent(UITextComponent(key, args, Vector4f(color), size, alignX = anchorX))

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        it.addChild(text("HealthText", "fps.health", listOf("${PLAYER_HEALTH.toInt()}"), 0f, 0f, 40f, 30f, 44f, RED))
        it.addChild(text("ScoreText", "fps.score", listOf("0"), 0f, 0f, 40f, 90f, 34f))
        it.addChild(text("WaveText", "fps.wave", listOf("1", "${WAVES.size}"), 1f, 0f, -40f, 30f, 44f, YELLOW))
        it.addChild(text("EnemiesText", "fps.enemies", listOf("${WAVES.first().size}"), 1f, 0f, -40f, 90f, 34f))
        it.addChild(text("TimeText", "fps.time", listOf("0:00"), 1f, 0f, -40f, 140f, 34f))
        it.addChild(FpsArenaProps.minimap())
        it.addChild(text("HintText", "fps.fight", listOf("1"), 0.5f, 0f, 0f, 200f, 40f, Vector4f(0.85f, 0.95f, 1f, 1f)))
    }

    fun arena(prefabs: PrefabsGenerator, assetsPrefix: String = "Assets/", scripted: Boolean = false): Scene {
        val scene = outdoors(SCENE_NAME)
        val props = FpsArenaProps(assetsPrefix)
        ARENA.forEach { scene.addChild(solid(it)) }
        scene.addChild(GameObject(NAVIGATION).addComponent(Transform(Vector3f(0f, 2f, 0f)))
            .addComponent(NavigationComponent(size = Vector3f(2f * HALF, 8f, 2f * HALF), stepHeight = NAV_STEP)))
        scene.addChild(player(START, START_WEAPONS, START_AMMO).also {
            it.addChild(WeaponSamples.firstPersonArms(prefabs, assetsPrefix))
        })
        props.breakables().forEach { scene.addChild(it) }
        PICKUPS.forEach { scene.addChild(props.pickup(it)) }
        scene.addChild(camera(START))
        WAVES.forEachIndexed { w, kinds ->
            kinds.forEachIndexed { i, kind ->
                val enemy = enemy(prefabs, enemyName(w + 1, i), kind, enemyStart(w + 1, i))
                if (kind == EnemyKind.SHOOTER) WeaponSamples.giveWeapon(enemy, assetsPrefix, WeaponSamples.SMG)
                if (scripted && w == 0) enemy.getComponent<AiComponent>()?.faction = WAITING_FACTION
                scene.addChild(enemy)
            }
        }
        scene.addChild(hud())
        if (scripted) scene.addChild(GameObject(CONTROLLER).addComponent(script(assetsPrefix, SCRIPT_FILE)))
        return scene
    }

    fun range(prefabs: PrefabsGenerator, assetsPrefix: String = "Assets/"): Scene {
        val scene = outdoors(FpsRange.SCENE_NAME)
        val props = FpsArenaProps(assetsPrefix)
        val range = FpsRange(props)
        val ammo = WeaponSamples.AMMO_ITEMS.associate { it.id to it.maxStack }
        val weapons = WeaponSamples.weaponSet().weapons.map { it.id }
        range.ground().forEach(scene::addChild)
        scene.addChild(player(FpsRange.START, weapons, ammo).also {
            it.addChild(WeaponSamples.firstPersonArms(prefabs, assetsPrefix))
        })
        range.contents().forEach(scene::addChild)
        scene.addChild(camera(FpsRange.START))
        scene.addChild(GameObject("RangeController").addComponent(script(assetsPrefix, FpsRange.SCRIPT_FILE)))
        return scene
    }

    private fun script(assetsPrefix: String, file: String) = ScriptComponent("${assetsPrefix}Scripts/$file")

    private fun outdoors(name: String): Scene {
        val sky = Texture(filePath = EngineDefaults.Textures.SKY_HDRI)
        val scene = Scene(name)
        scene.addComponent(EnvironmentComponent(skyTexture = sky, renderFog = false))
        scene.addComponent(ScenePhysicsComponent())
        scene.addChild(SceneSun.create())
        return scene
    }

    private fun camera(start: Vector3f) = GameObject(CAMERA)
        .addComponent(CameraComponent(isDefault = true, fov = 75f, nearPlane = 0.05f))
        .addComponent(Transform(Vector3f(start).add(0f, EYE_HEIGHT, 0f)))
        .addComponent(eyes())
}
