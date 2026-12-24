package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.graph.HUMANOID_CONTROLLER
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.DestructionMode
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.FractureSource
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.ecs.components.WeaponPoseComponent
import com.pafoid.skate.engine.ecs.systems.AiSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CharacterMotionSystem
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.GroundProbeSystem
import com.pafoid.skate.engine.ecs.systems.HealthSystem
import com.pafoid.skate.engine.ecs.systems.LocomotionSystem
import com.pafoid.skate.engine.ecs.systems.NavAgentSystem
import com.pafoid.skate.engine.ecs.systems.NavigationSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsFrameSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.SystemManager
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.gameplay.navigation.NavPathStatus
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.Keys
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.scripting.api.ScriptInput
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.SceneScriptNavigation
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.scripting.runtime.ScriptServices
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.engine.ui.UITextComponent
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The FPS arena's scene, and headless Plays of it on Bullet with the engine's navigation, AI, combat and character
 * systems, with and without `arena.kts`.
 */
class FpsArenaTemplateTest {
    private fun playerOf(scene: Scene): GameObject = scene.children.single { it.name == FpsArenaTemplate.PLAYER }

    private val dt = 1f / 60f
    private var world: IPhysics3D? = null

    @AfterEach
    fun tearDown() {
        world?.destroy()
    }

    private fun prefabs(): PrefabsGenerator {
        val assets = pathEchoAssets()
        return prefabsOver(assets)
    }

    private val script: String = FpsArenaTemplate::class.java.getResource(FpsArenaTemplate.SCRIPT_RESOURCE)!!.readText()

    private fun named(scene: Scene, name: String): GameObject = scene.findFirstByName(name) ?: error("no $name")

    private fun enemies(scene: Scene, wave: Int): List<GameObject> =
        FpsArenaTemplate.WAVES[wave - 1].indices.map { named(scene, FpsArenaTemplate.enemyName(wave, it)) }

    private fun inArena(p: Vector3f) = abs(p.x) < FpsArenaTemplate.HALF && abs(p.z) < FpsArenaTemplate.HALF && p.y > -1f

    @Test
    fun `the arena is walled and solid, and the navigation covers its floor`() {
        val scene = FpsArenaTemplate.arena(prefabs())
        FpsArenaTemplate.ARENA.forEach { box ->
            val go = named(scene, box.name)
            assertEquals(BodyType.Static, go.getComponent<RigidBody3D>()!!.bodyType, box.name)
            assertNotNull(go.getComponent<BoxCollider3D>(), box.name)
        }
        listOf("Wall_North", "Wall_South", "Wall_East", "Wall_West").forEach {
            val b = FpsArenaTemplate.ARENA.single { box -> box.name == it }
            assertEquals(FpsArenaTemplate.WALL_HEIGHT, b.center.y + b.half.y, 1e-4f, "$it is too high to jump over")
        }
        val nav = named(scene, FpsArenaTemplate.NAVIGATION)
        val size = nav.getComponent<NavigationComponent>()!!.size
        assertEquals(2f * FpsArenaTemplate.HALF, size.x)
        assertEquals(2f * FpsArenaTemplate.HALF, size.z)
        val center = nav.getComponent<Transform>()!!.translation
        assertTrue(center.y - size.y / 2f < 0f && center.y + size.y / 2f > FpsArenaTemplate.PLATFORM_HEIGHT + 1.8f, "floor and platform in the bounds")
        assertTrue(center.y - size.y / 2f > FpsArenaTemplate.PEN_Y + 10f, "the holding pen is not walkable")
    }

    @Test
    fun Arena_HasBreakablesHeldGunsAndAMinimap() {
        val scene = FpsArenaTemplate.arena(prefabs())
        val player = playerOf(scene)
        assertNotNull(player.getComponent<TraversalComponent>())
        val props = FpsArenaProps.CRATES.indices.map(FpsArenaProps::crateName) +
            FpsArenaProps.BARRELS.indices.map(FpsArenaProps::barrelName)
        props.map { named(scene, it) }.forEach {
            assertEquals(DestructionMode.SHATTER, it.requireComponent<DestructibleComponent>().mode, it.name)
            assertEquals(FractureSource.RUNTIME, it.requireComponent<DestructibleComponent>().fractureSource, it.name)
            val model = it.requireComponent<RenderComponent>().model?.path.orEmpty()
            assertTrue(model.startsWith("Assets/Models/"), "a project model to cut: $model")
        }
        val arms = player.children.single { it.name == WeaponSamples.ARMS }
        assertTrue(arms.requireComponent<WeaponPoseComponent>().firstPerson)
        val held = arms.children.map { it.requireComponent<HeldWeaponComponent>().weaponId }.toSet()
        assertEquals(WeaponSamples.weaponSet().weapons.map { it.id }.toSet(), held)
        val map = named(scene, FpsArenaProps.MINIMAP).requireComponent<UIMapComponent>()
        assertEquals(FpsArenaTemplate.PLAYER, map.target)
        assertTrue(map.follow && map.headingUp, "turns with the player")
        assertTrue(named(scene, "Map_Player").requireComponent<UIMapMarkerComponent>().showsFacing)
    }

    @Test
    fun Enemies_UseTheHumanoidController() {
        val scene = FpsArenaTemplate.arena(prefabs())
        FpsArenaTemplate.WAVES.indices.flatMap { enemies(scene, it + 1) }.forEach {
            assertEquals(HUMANOID_CONTROLLER, it.requireComponent<Animator>().controllerPath, it.name)
        }
    }

    @Test
    fun Files_GunModelsAreWrittenAndCredited(@TempDir project: File) {
        FpsArenaModels.write(File(project, "Assets"))
        WeaponModels.write(project)
        val paths = FpsArenaModels.PATHS + WeaponModels.PATHS
        paths.forEach { assertTrue(File(project, it).length() > 0, it) }
        val credits = File(project, ".skate/attribution.json").readText()
        listOf("service_pistol", "bolt_action_rifle_7_62", "Mateusz Sadek", "CC0").forEach {
            assertTrue(it in credits, it)
        }
        assertTrue(FpsArenaTemplate.ownFiles.containsAll(paths))
    }

    @Test
    fun `the player is a first-person, locally driven character with health and a pistol and rifle on fps-fire`() {
        val scene = FpsArenaTemplate.arena(prefabs())
        val player = playerOf(scene)
        assertEquals(InputSource.LOCAL, player.getComponent<InputStateComponent>()!!.source)
        assertNotNull(player.getComponent<CharacterBody3D>())
        assertNotNull(player.getComponent<PlayerController>())
        assertEquals(FpsArenaTemplate.PLAYER_HEALTH, player.getComponent<HealthComponent>()!!.max)
        val holder = player.getComponent<WeaponHolderComponent>()!!
        assertEquals(listOf(WeaponSamples.PISTOL, WeaponSamples.RIFLE), holder.weapons)
        assertEquals(FpsArenaTemplate.FIRE_ACTION, holder.fireAction)
        assertEquals(FpsArenaTemplate.EYE_HEIGHT, holder.eyeHeight, "the shot leaves from the eye, along the look")
        val reserve = player.getComponent<InventoryComponent>()!!.inventory
        listOf(WeaponSamples.AMMO_PISTOL, WeaponSamples.AMMO_RIFLE).forEach {
            assertTrue(reserve.count(it) > 0, "$it to start with")
        }
        val camera = named(scene, FpsArenaTemplate.CAMERA)
        assertTrue(camera.getComponent<CameraComponent>()!!.isDefault)
        val eyes = camera.getComponent<FirstPersonCameraComponent>()!!
        assertEquals(FpsArenaTemplate.PLAYER, eyes.targetName)
        assertTrue(eyes.look, "mouse and stick look")
        assertEquals(FpsArenaTemplate.EYE_HEIGHT, eyes.eyeHeight)
        assertEquals(0f, player.getComponent<Transform>()!!.rotation.y, "facing the arena (+Z)")

        val fire = FpsArenaTemplate.inputActions.actions.single { it.id == FpsArenaTemplate.FIRE_ACTION }
        assertTrue(ActionBinding.MouseButton(0) in fire.defaults, "left click fires")
    }

    @Test
    fun `every enemy is an AI character, wave 1 stands on the spawns and the later waves wait in the pen`() {
        val scene = FpsArenaTemplate.arena(prefabs())
        val start = FpsArenaTemplate.START
        FpsArenaTemplate.SPAWNS.forEach { spawn ->
            assertTrue(inArena(spawn), "$spawn in the arena")
            assertTrue(spawn.distance(start) >= 14f, "$spawn is away from the player's start")
        }
        assertTrue(FpsArenaTemplate.WAVES.all { it.size <= FpsArenaTemplate.SPAWNS.size }, "a spawn per enemy")
        FpsArenaTemplate.WAVES.forEachIndexed { w, kinds ->
            enemies(scene, w + 1).forEachIndexed { i, enemy ->
                val kind = kinds[i]
                assertEquals(InputSource.AI, enemy.getComponent<InputStateComponent>()!!.source, enemy.name)
                assertEquals(NavAgentMode.CHARACTER, enemy.getComponent<NavAgentComponent>()!!.mode, enemy.name)
                assertEquals(kind.health, enemy.getComponent<HealthComponent>()!!.max, enemy.name)
                val ai = enemy.getComponent<AiComponent>()!!
                assertEquals("enemy", ai.faction)
                val attack = enemy.children.firstNotNullOf { it.getComponent<AttackComponent>() }
                when (kind) {
                    FpsArenaTemplate.EnemyKind.RUSHER -> {
                        assertEquals(AttackKind.MELEE, attack.kind)
                        assertEquals(0f, ai.tuning.fleeHealth, "a rusher never flees")
                    }
                    FpsArenaTemplate.EnemyKind.SHOOTER -> {
                        assertEquals(AttackKind.RANGED, attack.kind)
                        assertTrue(ai.tuning.preferredRange > 0f && ai.tuning.strafe && ai.tuning.fleeHealth > 0f)
                    }
                }
                assertTrue(attack.actionId.isEmpty() && attack.interval == 0f, "${enemy.name}: only its AI fires it")
                val at = enemy.getComponent<Transform>()!!.translation
                if (w == 0) assertTrue(inArena(at), "${enemy.name} at $at") else assertTrue(at.y < FpsArenaTemplate.PEN_Y + 1f, "${enemy.name} at $at")
            }
        }
    }

    @Test
    fun `the script's waves and spawns are the template's`() {
        assertTrue(script.contains("val WAVE_SIZES = listOf(${FpsArenaTemplate.WAVES.joinToString { "${it.size}" }})"), "wave sizes")
        val spawns = Regex("""Vector3f\((-?[\d.]+)f, (-?[\d.]+)f, (-?[\d.]+)f\)""")
            .findAll(script.substringAfter("val SPAWNS = listOf(").substringBefore("\n)"))
            .map { m -> Vector3f(m.groupValues[1].toFloat(), m.groupValues[2].toFloat(), m.groupValues[3].toFloat()) }.toList()
        assertEquals(FpsArenaTemplate.SPAWNS, spawns)
        assertTrue(script.contains("\"${FpsArenaTemplate.PLAYER}\""))
        assertTrue(script.contains("\"Enemy_\${w}_\$i\""), "the enemies' names")
        assertEquals(FpsArenaTemplate.enemyName(2, 3), "Enemy_2_3")
    }

    @Test
    fun `the arena offers every weapon the player does not start with and ammo as pickups the weapon set knows`() {
        val scene = FpsArenaTemplate.arena(prefabs())
        val pickups = scene.children.mapNotNull { go ->
            go.getComponent<WeaponPickupComponent>()?.let { go.name to it }
        }.toMap()
        assertEquals(FpsArenaTemplate.PICKUPS.map { it.name }.toSet(), pickups.keys)
        val weapons = pickups.values.map { it.weaponId }.filter { it.isNotEmpty() }
        val set = WeaponSamples.weaponSet()
        assertEquals(set.weapons.map { it.id }.toSet() - FpsArenaTemplate.START_WEAPONS.toSet(), weapons.toSet())
        val ammo = WeaponSamples.AMMO_ITEMS.map { it.id }.toSet()
        assertEquals(emptyList<String>(), set.validate { it in ammo })
        assertTrue(pickups.values.all { it.respawnSeconds > 0f }, "the arena can be restocked")
    }

    @Test
    fun `the arena has no hud crosshair text, the engine's crosshair replaces it`() {
        val scene = FpsArenaTemplate.arena(prefabs())
        assertEquals(null, scene.findFirstByName("Crosshair"))
    }

    /** The engine's Play systems for this scene, on Bullet; [withScript] also runs `arena.kts`. */
    private inner class Play(withScript: Boolean, val source: String = script) {
        /** Actions reported pressed on the next frames, until cleared. */
        val pressed = HashSet<String>()
        var restarts = 0
        val events = EventSystem()
        val logger = LoggerService()
        val errors = ArrayList<ScriptErrorEvent>()
        val scene = FpsArenaTemplate.arena(prefabs(), scripted = withScript)
        val physics = PhysicsSystem(mockk(relaxed = true), null, PhysicsBackends.create(PhysicsBackend.BULLET).also { world = it })
        val navigation = NavigationSystem { physics.queries }
        val combat = CombatSystem(events) { physics.queries }
        val library = WeaponLibrary().also { it.define(WeaponSamples.weaponSet()) }
        val player = playerOf(scene)
        val health = player.getComponent<HealthComponent>()!!

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            val cameras = mockk<CameraManager>(relaxed = true).also { every { it.camera } returns CameraComponent() }
            SystemManager().apply {
                addSystem(TransformSystem())
                addSystem(physics)
                addSystem(PhysicsFrameSystem(physics))
                addSystem(GroundProbeSystem(physics.groundQueries))
                addSystem(combat)
                addSystem(WeaponSystem(events, { physics.queries }, library, combat))
                addSystem(HealthSystem(events))
                addSystem(navigation)
                addSystem(AiSystem(events, navigation, combat, { physics.queries }))
                addSystem(NavAgentSystem(navigation))
                addSystem(LocomotionSystem(cameras, null, events))
                addSystem(CharacterMotionSystem())
                if (withScript) {
                    addSystem(ScriptingSystem(
                        logger, events,
                        services = ScriptServices(
                            input = object : ScriptInput {
                                override fun isKeyDown(key: Int) = false
                                override fun isKeyPressed(key: Int) = false
                                override fun isKeyReleased(key: Int) = false
                                override fun isMouseButtonDown(button: Int) = false
                                override fun action(name: String) = if (name in pressed) 1f else 0f
                                override fun isActionDown(name: String) = name in pressed
                                override fun wasActionPressed(name: String) = name in pressed
                            },
                            teleport = physics::teleport, navigation = SceneScriptNavigation(navigation::navigationAt),
                            restart = { restarts++ },
                        ),
                        compileExecutor = Executor(Runnable::run),
                        readBytes = { scriptBytes(it) },
                        hosts = ScriptHostRegistry().apply { register(KotlinScriptHost()) },
                    ))
                }
                start()
                loadScene(scene)
                manager = this
            }
            scene.isRunning = true
        }

        private fun scriptBytes(path: String): ByteArray? = when (path) {
            PATH -> source.toByteArray()
            else -> null
        }

        lateinit var manager: SystemManager

        fun frames(n: Int) = repeat(n) { manager.update(dt) }

        fun seconds(s: Float) = frames((s / dt).toInt())

        fun hud(name: String): UITextComponent = named(scene, name).getComponent<UITextComponent>()!!

        fun kill(enemy: GameObject) = events.publish(HitEvent(player, enemy, 10_000f, "physical", Vector3f(), Vector3f()))

        fun position(go: GameObject): Vector3f = CharacterBodies.of(go)?.getWorldPosition() ?: go.getComponent<Transform>()!!.translation
    }

    @Test
    fun `the baked navigation reaches the platform up a ramp and goes round the cover`() {
        val play = Play(withScript = false)
        play.frames(2)
        val grid = play.navigation.navigationAt(Vector3f()) ?: error("not baked")
        val top = Vector3f(0f, FpsArenaTemplate.PLATFORM_HEIGHT, 12f)
        val up = grid.findPath(FpsArenaTemplate.START, top)
        assertEquals(NavPathStatus.COMPLETE, up.status, "a path up to the platform")
        assertEquals(FpsArenaTemplate.PLATFORM_HEIGHT, up.points.last().y, 0.3f)
        assertTrue(up.points.any { abs(it.x) > 4f && it.y > 0.3f && it.y < FpsArenaTemplate.PLATFORM_HEIGHT - 0.3f } || up.length > 20f,
            "by a ramp: ${up.points}")
        val behindCover = grid.findPath(Vector3f(0f, 0f, 1f), Vector3f(0f, 0f, 5f))
        assertEquals(NavPathStatus.COMPLETE, behindCover.status)
        assertTrue(behindCover.length > 4.5f, "round Cover_5, not through it: ${behindCover.length}")
        FpsArenaTemplate.SPAWNS.forEach { assertTrue(grid.isWalkable(it) || grid.nearestWalkable(it, 0.5f) != null, "$it walkable") }
    }

    @Test
    fun `wave 1 chases the player and hurts it, and the player's gun kills an enemy`() {
        val play = Play(withScript = true)
        val wave = enemies(play.scene, 1)
        var steps = 0
        val states = LinkedHashSet<AiState>()
        while (play.health.current >= play.health.max && steps++ < (20f / dt).toInt()) {
            play.manager.update(dt)
            wave.forEach { states += it.getComponent<AiComponent>()!!.state }
        }
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
        assertTrue(play.health.current < play.health.max, "hurt within 20 s: states $states, enemies at ${wave.map(play::position)}")
        assertTrue(AiState.CHASE in states && AiState.ATTACK in states, "$states")

        // Aim at the nearest enemy's chest, as the first-person look does, and fire until it falls.
        val eye = Vector3f(play.position(play.player)).add(0f, FpsArenaTemplate.EYE_HEIGHT, 0f)
        val target = wave.filter { !it.getComponent<HealthComponent>()!!.dead }.minBy { play.position(it).distance(eye) }
        val holder = play.player.getComponent<WeaponHolderComponent>()!!
        val controller = play.player.getComponent<PlayerController>()!!
        val targetHealth = target.getComponent<HealthComponent>()!!
        var shots = 0
        while (!targetHealth.dead && shots < 200) {
            val chest = Vector3f(play.position(target)).add(0f, 1.2f, 0f)
            val from = Vector3f(play.position(play.player)).add(0f, FpsArenaTemplate.EYE_HEIGHT, 0f)
            val to = Vector3f(chest).sub(from)
            controller.aimYaw = atan2(to.x, to.z)
            controller.aimPitch = Math.toDegrees(-atan2(to.y.toDouble(), hypot(to.x, to.z).toDouble())).toFloat()
            holder.requestFire()
            shots++
            play.frames(1)
        }
        assertTrue(targetHealth.dead, "${target.name} killed: health ${targetHealth.current} after $shots shots")
        play.frames(2)
        assertEquals(AiState.DEAD, target.getComponent<AiComponent>()!!.state)
    }

    @Test
    fun `clearing a wave sends the next one in from the pen, and clearing every wave wins`() {
        val play = Play(withScript = true)
        play.frames(5)
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
        assertEquals("fps.fight", play.hud("HintText").key)
        assertEquals(listOf("1", "3"), play.hud("WaveText").args)
        assertEquals(listOf("3"), play.hud("EnemiesText").args)

        var expectedScore = 0
        for (wave in 1..FpsArenaTemplate.WAVES.size) {
            val group = enemies(play.scene, wave)
            if (wave > 1) {
                play.frames(10)
                assertEquals("fps.incoming", play.hud("HintText").key, "wave $wave announced")
                assertTrue(group.all { play.position(it).y < FpsArenaTemplate.PEN_Y + 2f }, "wave $wave still in the pen")
                play.seconds(4f)
                group.forEachIndexed { i, enemy ->
                    val p = play.position(enemy)
                    assertTrue(inArena(p), "${enemy.name} entered the arena: $p")
                    val spawn = FpsArenaTemplate.SPAWNS[i]
                    assertTrue(abs(p.x - spawn.x) < 3f && abs(p.z - spawn.z) < 3f, "${enemy.name} near $spawn: $p")
                }
                assertEquals(listOf("$wave", "3"), play.hud("WaveText").args)
                assertEquals(listOf("${group.size}"), play.hud("EnemiesText").args)
            } else {
                play.seconds(2.5f)
            }
            group.dropLast(1).forEach(play::kill)
            play.frames(3)
            assertEquals(listOf("1"), play.hud("EnemiesText").args, "wave $wave: one left")
            play.kill(group.last())
            play.frames(3)
            expectedScore += group.size * 100 + 250
            assertEquals(listOf("$expectedScore"), play.hud("ScoreText").args, "after wave $wave")
        }
        val hint = play.hud("HintText")
        assertEquals("fps.won", hint.key)
        assertEquals("$expectedScore", hint.args[1])
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
        // Removed 5 s after their death, they still count as down.
        play.seconds(6f)
        assertEquals("fps.won", play.hud("HintText").key)
        assertSame(null, play.scene.findFirstByName(FpsArenaTemplate.enemyName(1, 0)))
    }

    @Test
    fun `the HUD shows the player's health, its death loses for good, and fps-restart restarts the arena`() {
        val play = Play(withScript = true)
        play.seconds(2.5f)
        val enemy = enemies(play.scene, 1).first()
        play.events.publish(HitEvent(enemy, play.player, 30f, "physical", Vector3f(), Vector3f()))
        play.frames(3)
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
        assertEquals(listOf("${(play.health.current).toInt()}"), play.hud("HealthText").args)
        assertTrue(play.health.current <= FpsArenaTemplate.PLAYER_HEALTH - 30f)
        assertEquals(0, play.restarts, "no restart unasked")

        play.events.publish(HitEvent(enemy, play.player, 10_000f, "physical", Vector3f(), Vector3f()))
        play.frames(3)
        assertTrue(play.health.dead)
        val hint = play.hud("HintText")
        assertEquals("fps.lost", hint.key)
        assertEquals(listOf("1", "0"), hint.args)
        assertTrue(named(play.scene, "HintText").getComponent<UIElementComponent>()!!.visible)
        assertEquals(listOf("0"), play.hud("HealthText").args)
        // Lost for good: the timer stops and clearing every wave afterwards does not win.
        val time = play.hud("TimeText").args
        FpsArenaTemplate.WAVES.indices.forEach { w -> enemies(play.scene, w + 1).forEach(play::kill) }
        play.seconds(1f)
        assertEquals("fps.lost", play.hud("HintText").key)
        assertEquals(time, play.hud("TimeText").args)
        assertEquals(0, play.restarts)

        // One request per frame the action is pressed: the engine reloads the scene after that frame.
        play.pressed += FpsArenaTemplate.RESTART_ACTION
        play.frames(1)
        assertEquals(1, play.restarts)
        play.pressed.clear()
        play.frames(3)
        assertEquals(1, play.restarts)
        assertEquals(emptyList<Any>(), play.errors.map { it.error })
    }

    @Test
    fun `the end texts name the restart action, which is bound to R and gamepad Y`() {
        val action = FpsArenaTemplate.inputActions.actions.single { it.id == FpsArenaTemplate.RESTART_ACTION }
        assertTrue(ActionBinding.Key(Keys.R) in action.defaults && ActionBinding.GamepadButton(GamepadConstants.BUTTON_Y) in action.defaults)
        assertTrue(script.contains("val RESTART = \"${FpsArenaTemplate.RESTART_ACTION}\"") && script.contains("ctx.scene.restart()"))
        assertTrue(FpsArenaTemplate.instructions.lines.any { FpsArenaTemplate.RESTART_ACTION in it.actions })
    }

    private companion object {
        const val PATH = "Assets/Scripts/arena.kts"
    }
}
