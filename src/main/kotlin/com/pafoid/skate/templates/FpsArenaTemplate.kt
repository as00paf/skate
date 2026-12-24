package com.pafoid.skate.templates

import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.prefab.PrefabType
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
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
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.gameplay.CharacterActions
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
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.joml.Vector3f
import org.joml.Vector4f
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * The "FPS arena" template: a walled 30 × 30 m arena with cover boxes and a platform reached by two ramps. The player
 * looks with the mouse or right stick (`FirstPersonCameraComponent`) and shoots with a RANGED `AttackComponent`. Enemies
 * come in [WAVES]: Rushers (melee, fast) and Shooters (ranged, keep their distance, strafe, flee when hurt), each an
 * engine AI ([AiComponent]) walking the baked navigation grid through its own character controller.
 *
 * Every enemy is in the scene from the start. Wave 1 stands in the arena; the others wait in the [PEN] far below the
 * floor, out of sight and hearing, until `Assets/Scripts/arena.kts` puts them on the [SPAWNS] and sends them at the
 * player. The script also keeps the score, the timer and the HUD, ends the game when every wave is down (won) or the
 * player's health reaches 0 (lost), and restarts the arena on [RESTART_ACTION] (`ctx.scene.restart()`, as the pause
 * menu's Restart).
 */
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

    const val FIRE_ACTION = "fps.fire"
    const val AIM_ACTION = "fps.aim"
    const val RESTART_ACTION = "fps.restart"
    const val RELOAD_ACTION = "fps.reload"
    const val NEXT_ACTION = "fps.next"

    /** Metres: half the arena's inner side, and its wall height (too high to jump out from the platform). */
    const val HALF = 15f
    const val WALL_HEIGHT = 4.5f
    const val WALL_THICKNESS = 0.5f
    const val PLATFORM_HEIGHT = 2.5f
    /** The holding pen's floor top, far enough below the arena that waiting enemies neither see nor hear it. */
    const val PEN_Y = -60f

    const val PLAYER_HEALTH = 100f
    const val PLAYER_RADIUS = 0.3f
    const val PLAYER_HEIGHT = 1.8f
    const val EYE_HEIGHT = 1.6f
    const val CHARACTER_MASS = 80f
    val START: Vector3f get() = Vector3f(0f, 0.05f, -12f)

    enum class EnemyKind(val label: String, val health: Float, val color: Vector4f) {
        RUSHER("Rusher", 50f, Vector4f(0.85f, 0.25f, 0.2f, 1f)),
        SHOOTER("Shooter", 75f, Vector4f(0.25f, 0.45f, 0.9f, 1f)),
    }

    /** Enemy kinds per wave, in order. The script names each enemy [enemyName] and counts the waves from it. */
    val WAVES: List<List<EnemyKind>> = listOf(
        listOf(EnemyKind.RUSHER, EnemyKind.RUSHER, EnemyKind.SHOOTER),
        listOf(EnemyKind.RUSHER, EnemyKind.RUSHER, EnemyKind.RUSHER, EnemyKind.SHOOTER, EnemyKind.SHOOTER),
        List(4) { EnemyKind.RUSHER } + List(4) { EnemyKind.SHOOTER },
    )

    /** Where a wave's enemies enter, in order (feet height), all at least 14 m from [START]. */
    val SPAWNS: List<Vector3f> = listOf(
        Vector3f(-12f, 0f, 12f), Vector3f(12f, 0f, 12f), Vector3f(0f, PLATFORM_HEIGHT, 12f), Vector3f(-6f, 0f, 7f),
        Vector3f(6f, 0f, 7f), Vector3f(-13f, 0f, 1f), Vector3f(13f, 0f, 1f), Vector3f(0f, 0f, 7f),
    )

    /** 1-based [wave], 0-based [index]: `Enemy_2_0` is wave 2's first enemy. */
    fun enemyName(wave: Int, index: Int) = "Enemy_${wave}_$index"

    val RUSHER_PROFILE: AiProfile get() = AiProfile(
        sightRange = 40f, fieldOfView = 140f, reactionTime = 0.3f, memoryTime = 8f,
        preferredRange = 0f, aimError = 0f, fleeHealth = 0f, alertAllies = 20f, wanderRadius = 4f,
    )
    val SHOOTER_PROFILE: AiProfile get() = AiProfile(
        sightRange = 40f, fieldOfView = 120f, reactionTime = 0.5f, memoryTime = 8f,
        preferredRange = 12f, aimError = 5f, burstShots = 3, burstPause = 1.2f, strafe = true,
        fleeHealth = 0.25f, fleeTime = 3f, alertAllies = 20f, wanderRadius = 4f,
    )

    val START_WEAPONS = listOf(WeaponSamples.PISTOL, WeaponSamples.RIFLE)
    val START_AMMO = mapOf(WeaponSamples.AMMO_PISTOL to 36, WeaponSamples.AMMO_RIFLE to 90)

    /** Pickups around the arena, clear of the cover boxes and crates. */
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
            "Pickup_RifleAmmo", Vector3f(-2f, 0.3f, -10f),
            WeaponSamples.Offer(ammoItem = WeaponSamples.AMMO_RIFLE, ammoCount = 60),
        ),
        PickupSpec(
            "Pickup_PistolAmmo", Vector3f(2f, 0.3f, -10f),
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

    fun rusherFists() = AttackComponent(AttackKind.MELEE, cooldown = 0.9f, damage = 12f, range = 1.6f, radius = 0.5f, height = 1.2f)
    fun shooterGun() = AttackComponent(AttackKind.RANGED, cooldown = 0.3f, damage = 5f, range = 35f, height = 1.45f)

    /** A static axis-aligned box, or a ramp tilted by [roll] degrees about Z. */
    data class ArenaBox(val name: String, val center: Vector3f, val half: Vector3f, val color: Vector4f, val roll: Float = 0f)

    val BARRELS: Map<String, Vector3f> = mapOf(
        "Barrel_1" to Vector3f(-8f, BARREL_HALF_HEIGHT, 0f), "Barrel_2" to Vector3f(8f, BARREL_HALF_HEIGHT, 0f),
    )
    private const val BARREL_HALF_HEIGHT = 0.4276f
    private const val BARREL_STRENGTH = 40f
    private const val BARREL_BLAST_RADIUS = 4f
    private const val BARREL_BLAST_DAMAGE = 100f
    private const val BARREL_BLAST_IMPULSE = 300f

    private val FLOOR = Vector4f(0.42f, 0.44f, 0.48f, 1f)
    private val WALL = Vector4f(0.7f, 0.72f, 0.76f, 1f)
    private val COVER = Vector4f(0.75f, 0.55f, 0.3f, 1f)
    private val PLATFORM = Vector4f(0.4f, 0.55f, 0.45f, 1f)
    private val PEN_COLOR = Vector4f(0.2f, 0.2f, 0.22f, 1f)
    private val YELLOW = Vector4f(1f, 0.85f, 0.1f, 1f)
    private val RED = Vector4f(1f, 0.35f, 0.3f, 1f)

    /** The ramps rise along X from the floor at |x| = 10 to the platform's edge at |x| = 4. */
    private const val RAMP_RUN = 6f
    private const val RAMP_HALF_THICKNESS = 0.15f

    val ARENA: List<ArenaBox> = buildList {
        add(ArenaBox("Floor", Vector3f(0f, -0.5f, 0f), Vector3f(HALF + WALL_THICKNESS, 0.5f, HALF + WALL_THICKNESS), FLOOR))
        val t = WALL_THICKNESS / 2f
        val h = WALL_HEIGHT / 2f
        add(ArenaBox("Wall_North", Vector3f(0f, h, HALF + t), Vector3f(HALF + 2 * t, h, t), WALL))
        add(ArenaBox("Wall_South", Vector3f(0f, h, -HALF - t), Vector3f(HALF + 2 * t, h, t), WALL))
        add(ArenaBox("Wall_East", Vector3f(HALF + t, h, 0f), Vector3f(t, h, HALF), WALL))
        add(ArenaBox("Wall_West", Vector3f(-HALF - t, h, 0f), Vector3f(t, h, HALF), WALL))
        add(ArenaBox("Platform", Vector3f(0f, PLATFORM_HEIGHT / 2f, 12f), Vector3f(4f, PLATFORM_HEIGHT / 2f, 3f), PLATFORM))
        val angle = Math.toDegrees(atan2(PLATFORM_HEIGHT, RAMP_RUN).toDouble()).toFloat()
        val halfLength = sqrt(RAMP_RUN * RAMP_RUN + PLATFORM_HEIGHT * PLATFORM_HEIGHT) / 2f
        // Lowered so the ramp's top face, not its centre, runs from the floor to the platform's top.
        val y = PLATFORM_HEIGHT / 2f - RAMP_HALF_THICKNESS / cos(Math.toRadians(angle.toDouble())).toFloat()
        add(ArenaBox("Ramp_West", Vector3f(-4f - RAMP_RUN / 2f, y, 12f), Vector3f(halfLength, RAMP_HALF_THICKNESS, 1.5f), PLATFORM, roll = angle))
        add(ArenaBox("Ramp_East", Vector3f(4f + RAMP_RUN / 2f, y, 12f), Vector3f(halfLength, RAMP_HALF_THICKNESS, 1.5f), PLATFORM, roll = -angle))
        add(ArenaBox("Cover_1", Vector3f(-8f, 0.6f, -2f), Vector3f(1.5f, 0.6f, 0.4f), COVER))
        add(ArenaBox("Cover_2", Vector3f(8f, 0.6f, -2f), Vector3f(1.5f, 0.6f, 0.4f), COVER))
        add(ArenaBox("Cover_3", Vector3f(-4f, 0.6f, -8f), Vector3f(0.4f, 0.6f, 1.5f), COVER))
        add(ArenaBox("Cover_4", Vector3f(4f, 0.6f, -8f), Vector3f(0.4f, 0.6f, 1.5f), COVER))
        add(ArenaBox("Cover_5", Vector3f(0f, 0.6f, 3f), Vector3f(2f, 0.6f, 0.4f), COVER))
        add(ArenaBox("Crate_1", Vector3f(-11f, 1f, -6f), Vector3f(1f, 1f, 1f), COVER))
        add(ArenaBox("Crate_2", Vector3f(11f, 1f, -6f), Vector3f(1f, 1f, 1f), COVER))
        add(ArenaBox(PEN, Vector3f(0f, PEN_Y - 0.5f, 0f), Vector3f(25f, 0.5f, 10f), PEN_COLOR))
    }

    private val strings = listOf(
        "fps.health=Health  %s",
        "fps.score=Score  %s",
        "fps.wave=Wave  %s / %s",
        "fps.enemies=Enemies left  %s",
        "fps.time=Time  %s",
        "fps.incoming=Wave %s incoming!",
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
        "fps.fight=Vague %s : combattez !",
        "fps.won=Arène nettoyée en %s !  Score %s.  {action:$RESTART_ACTION} pour rejouer",
        "fps.lost=Vous êtes tombé à la vague %s.  Score %s.  {action:$RESTART_ACTION} pour réessayer",
    )

    override val id = ID
    override val category = TemplateCategory.SAMPLE
    override val icon = Icons.CROSSHAIRS
    override val sceneNames = listOf(SCENE_NAME)
    override val pauseMenu = TemplatePauseMenu.ARCADE

    override val instructions = TemplateInstructions(
        "Survive three waves of enemies in the arena",
        "Survivez à trois vagues d'ennemis dans l'arène",
        listOf(
            InstructionLine("move", listOf(CharacterActions.MOVE_Y, CharacterActions.MOVE_X), "move", "se déplacer"),
            InstructionLine(
                "look", listOf(CharacterActions.LOOK_X, CharacterActions.LOOK_Y), "look (mouse)", "regarder (souris)",
            ),
            InstructionLine("fire", listOf(FIRE_ACTION), "fire", "tirer"),
            InstructionLine("aim", listOf(AIM_ACTION), "aim down sights (hold)", "viser avec l'arme (maintenir)"),
            InstructionLine("reload", listOf(RELOAD_ACTION), "reload", "recharger"),
            InstructionLine(
                "weapon", listOf(NEXT_ACTION),
                "next weapon (walk over a pickup to collect it)",
                "arme suivante (marchez sur un objet pour le ramasser)",
            ),
            InstructionLine(
                "slots", WeaponSlot.entries.map { it.action },
                "rifles, pistol, launchers, throwables",
                "fusils, pistolet, lanceurs, objets à lancer",
            ),
            InstructionLine("run", listOf(CharacterActions.SPRINT), "run", "courir"),
            InstructionLine("jump", listOf(CharacterActions.JUMP), "jump", "sauter"),
            InstructionLine("restart", listOf(RESTART_ACTION), "restart", "recommencer"),
        ),
    )
    override val ownFiles =
        listOf("Assets/Scripts/$SCRIPT_FILE", ProjectActionSet.DEFAULT_PATH) + WeaponSamples.OWNED_FILES

    /** Walking, looking and jumping are the engine's character actions. */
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
                defaults = listOf(ActionBinding.Key(Keys.E), ActionBinding.GamepadButton(GamepadConstants.BUTTON_X)),
            ),
            ProjectAction(
                id = NEXT_ACTION, name = "Next weapon", category = "FPS",
                defaults = listOf(ActionBinding.Key(Keys.Q), ActionBinding.GamepadButton(GamepadConstants.BUTTON_LB)),
            ),
            ProjectAction(
                id = RESTART_ACTION, name = "Restart", category = "FPS",
                defaults = listOf(ActionBinding.Key(Keys.R), ActionBinding.GamepadButton(GamepadConstants.BUTTON_Y)),
            ),
        ),
    )

    override fun writeFiles(ctx: TemplateContext) {
        val script = File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").also { it.parentFile.mkdirs() }
        val input = FpsArenaTemplate::class.java.getResourceAsStream(SCRIPT_RESOURCE) ?: error("Missing resource $SCRIPT_RESOURCE")
        input.use { source -> script.outputStream().use { source.copyTo(it) } }
        WeaponSamples.writeFiles(ctx.projectDir)
        File(ctx.assetsDir, ProjectLayout.STRINGS_FILE).appendText(strings.joinToString("\n", postfix = "\n"))
        File(ctx.assetsDir, Instructions.FR_STRINGS_FILE).appendText(stringsFr.joinToString("\n", postfix = "\n"))
    }

    override fun buildScenes(ctx: TemplateContext, prefabs: PrefabsGenerator): List<Scene> =
        listOf(arena(prefabs, File(ctx.assetsDir, "Scripts/$SCRIPT_FILE").absolutePath))

    override fun configure(project: Project) {
        project.description =
            "First-person arena: survive three waves of Rushers and Shooters with guns, launchers and grenades"
    }

    private fun material(color: Vector4f) = Material(baseColor = Vector4f(color), roughnessFactor = 0.8f)

    // The cube model spans -1..1, scaled by the half extents; Bullet scales the unit box collider with the transform.
    private fun solid(b: ArenaBox) = GameObject(b.name)
        .addComponent(Transform(Vector3f(b.center), Vector3f(b.half)).also { it.rotation.z = b.roll })
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material(b.color)))
        .addComponent(RigidBody3D(0f, BodyType.Static).also { it.friction = 1f })
        .addComponent(BoxCollider3D(Vector3f(1f)))

    /** No model: the camera is the player's eyes. The weapon holder fires along the look. */
    private fun player() = GameObject(PLAYER)
        .addComponent(Transform(START))
        .addComponent(CharacterBody3D(radius = PLAYER_RADIUS, height = PLAYER_HEIGHT - 2f * PLAYER_RADIUS, mass = CHARACTER_MASS))
        .addComponent(InputStateComponent(source = InputSource.LOCAL))
        .addComponent(PlayerController())
        .addComponent(GroundStateComponent())
        .addComponent(LocomotionComponent())
        .addComponent(HealthComponent(max = PLAYER_HEALTH))
        .let { WeaponSamples.arm(it, START_WEAPONS, START_AMMO) }
        .also {
            it.getComponent<WeaponHolderComponent>()?.apply {
                fireAction = FIRE_ACTION
                aimAction = AIM_ACTION
                reloadAction = RELOAD_ACTION
                nextAction = NEXT_ACTION
                eyeHeight = EYE_HEIGHT
            }
        }

    private fun barrel(prefabs: PrefabsGenerator, name: String, at: Vector3f) =
        prefabs.spawn(PrefabType.BARREL, Vector3f(at)).apply {
            this.name = name
            getComponent<RenderComponent>()?.material?.baseColor?.set(RED)
            addComponent(
                DestructibleComponent(
                    mode = DestructionMode.REMOVE, integrity = BARREL_STRENGTH, surface = "metal",
                    explosionRadius = BARREL_BLAST_RADIUS, explosionDamage = BARREL_BLAST_DAMAGE,
                    explosionImpulse = BARREL_BLAST_IMPULSE,
                ),
            )
        }

    /** Facing the player's start. */
    private fun enemy(prefabs: PrefabsGenerator, name: String, kind: EnemyKind, at: Vector3f): GameObject {
        val clips = listOf(EngineDefaults.Animations.IDLE_0, EngineDefaults.Animations.RUNNING, EngineDefaults.Animations.JUMP, EngineDefaults.Animations.FALLING_IDLE)
        val feet = Vector3f(at).add(0f, 0.05f, 0f)
        return prefabs.spawnAnimatedCharacter(name, feet, EngineDefaults.Animations.WALKING, clips).apply {
            getComponent<Transform>()?.rotation?.y = 180f
            getComponent<RenderComponent>()?.material = material(kind.color)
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

    /** Wave 1 on the spawns; the later waves in a row in the pen, a wave per line. */
    fun enemyStart(wave: Int, index: Int): Vector3f =
        if (wave == 1) Vector3f(SPAWNS[index % SPAWNS.size])
        else Vector3f(-20f + 2.5f * index, PEN_Y, -6f + 4f * (wave - 2))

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
        it.addChild(text("HintText", "fps.fight", listOf("1"), 0.5f, 0f, 0f, 200f, 40f, Vector4f(0.85f, 0.95f, 1f, 1f)))
    }

    fun arena(prefabs: PrefabsGenerator, scriptPath: String? = null): Scene {
        val scene = Scene(SCENE_NAME)
        scene.addComponent(EnvironmentComponent(skyTexture = Texture(filePath = EngineDefaults.Textures.SKY_HDRI), renderFog = false))
            .addComponent(ScenePhysicsComponent())
        scene.addChild(SceneSun.create())
        ARENA.forEach { scene.addChild(solid(it)) }
        // Baked when Play starts; the editor's Bake saves it as a .nav asset.
        scene.addChild(GameObject(NAVIGATION).addComponent(Transform(Vector3f(0f, 2f, 0f)))
            .addComponent(NavigationComponent(size = Vector3f(2f * HALF, 8f, 2f * HALF))))
        scene.addChild(player())
        PICKUPS.forEach {
            scene.addChild(WeaponSamples.pickup(it.name, it.at, it.offer))
        }
        BARRELS.forEach { (name, at) -> scene.addChild(barrel(prefabs, name, at)) }
        scene.addChild(
            GameObject(CAMERA)
                .addComponent(CameraComponent(isDefault = true, fov = 75f, nearPlane = 0.05f))
                .addComponent(Transform(Vector3f(START).add(0f, EYE_HEIGHT, 0f)))
                .addComponent(FirstPersonCameraComponent(targetName = PLAYER, eyeHeight = EYE_HEIGHT, forwardOffset = 0.1f, pitch = 0f))
        )
        WAVES.forEachIndexed { w, kinds ->
            kinds.forEachIndexed { i, kind -> scene.addChild(enemy(prefabs, enemyName(w + 1, i), kind, enemyStart(w + 1, i))) }
        }
        scene.addChild(hud())
        if (scriptPath != null) scene.addChild(GameObject(CONTROLLER).addComponent(ScriptComponent(scriptPath)))
        return scene
    }
}
