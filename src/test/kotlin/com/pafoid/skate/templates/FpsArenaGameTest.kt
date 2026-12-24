package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.gameplay.weapons.Ammo
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UITextComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import kotlin.io.path.createTempDirectory
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FpsArenaGameTest {
    private val dir = createTempDirectory("skate-fps-game").toFile()
    private val session = emptyHeadlessEditorSession { _, _ -> }

    @BeforeAll
    fun create() {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "FpsGame")
            put("folder", dir.path)
            put("template", FpsArenaTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }

    @AfterAll
    fun cleanup() {
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    private class Frame(val number: Int, val scene: Scene, val physics: PhysicsSystem) {
        val player: GameObject = scene.named(FpsArenaTemplate.PLAYER)
        val health: HealthComponent = player.requireComponent()
        val traversal: TraversalComponent = player.requireComponent()
        val seconds: Float get() = number / FPS.toFloat()
        val enemies: List<GameObject>
            get() = scene.children.filter { it.name.startsWith("Enemy_") && feet(it).y > -5f && !dead(it) }

        private fun dead(go: GameObject) = go.requireComponent<HealthComponent>().dead
    }

    private class Played(val fractured: List<Fractured>)

    private fun play(
        seconds: Float, input: String = "", edit: (Scene) -> Unit = {}, eachFrame: (Frame) -> Unit,
    ): Played {
        val serializer = session.engine.serializer
        val scene = ScenePlaySnapshot.capture(session.scene(FpsArenaTemplate.SCENE_NAME), serializer).decode(serializer)
        edit(scene)
        val host = session.playEngine()
        val fractured = ArrayList<Fractured>()
        val listener: (Fractured) -> Unit = { fractured += it }
        host.engine.eventSystem.subscribe(listener)
        val timeline = InputTimeline.parse(input)
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            val physics = requireNotNull(host.engine.systemManager.getSystem<PhysicsSystem>())
            val run = ScenePlayer(1f / FPS, timeline).play(world, (seconds * FPS).toInt()) { frame ->
                if (frame > 0) eachFrame(Frame(frame, requireNotNull(host.engine.sceneManager.currentScene), physics))
            }
            assertEquals(emptyList<String>(), run.unknownActions)
            run
        }
        host.engine.eventSystem.unsubscribe(Fractured::class, listener)
        assertEquals(emptyList<Any>(), played.scriptErrors)
        return Played(fractured)
    }

    private fun withoutEnemies(scene: Scene) =
        scene.children.filter { it.name.startsWith("Enemy_") }.forEach { scene.removeChild(it) }

    private fun aim(frame: Frame, at: Vector3f, yawError: Float = 0f, pitchError: Float = 0f) {
        val eye = feet(frame.player).add(0f, FpsArenaTemplate.EYE_HEIGHT, 0f)
        val to = Vector3f(at).sub(eye)
        val controller = frame.player.requireComponent<PlayerController>()
        controller.aimYaw = atan2(to.x, to.z) + Math.toRadians(yawError.toDouble()).toFloat()
        controller.aimPitch = Math.toDegrees(-atan2(to.y, hypot(to.x, to.z)).toDouble()).toFloat() + pitchError
    }

    @Test
    fun Idle_ThePlayerLoses() {
        var died = Float.NaN
        var hint = ""
        play(30f) { f ->
            if (died.isNaN() && f.health.dead) died = f.seconds
            hint = f.scene.named("HintText").requireComponent<UITextComponent>().key
        }
        assertTrue(died in 8f..25f, "time to react, then a loss: $died s")
        assertEquals("fps.lost", hint)
    }

    @Test
    fun StandingBeginner_ClearsTheFirstWave() {
        repeat(2) { seed ->
            val beginner = Beginner(Random(seed))
            var wave = 1
            var health = FpsArenaTemplate.PLAYER_HEALTH
            play(45f) { f ->
                beginner.play(f)
                val now = f.scene.named("WaveText").requireComponent<UITextComponent>().args.first().toInt()
                if (now == 2 && wave == 1) health = f.health.current
                wave = maxOf(wave, now)
            }
            assertTrue(wave >= 2, "seed $seed stayed on wave $wave")
            assertTrue(health >= FpsArenaTemplate.PLAYER_HEALTH * 0.3f, "seed $seed left wave 1 with $health")
        }
    }

    private inner class Beginner(private val random: Random) {
        private var target: GameObject? = null
        private var seenFor = 0f
        private var next = 0f
        private var yawError = 0f
        private var pitchError = 0f

        fun play(f: Frame) {
            val seen = f.enemies.filter { sees(f, it) }.minByOrNull { feet(it).distance(feet(f.player)) }
            if (seen !== target) seenFor = 0f
            target = seen
            if (seen == null) return
            seenFor += 1f / FPS
            aim(f, chest(seen), yawError, pitchError)
            if (seenFor <= REACTION || f.seconds <= next) return
            next = f.seconds + SHOT_INTERVAL
            yawError = spread()
            pitchError = spread()
            fire(f.player)
        }

        private fun sees(f: Frame, enemy: GameObject): Boolean {
            val eye = feet(f.player).add(0f, FpsArenaTemplate.EYE_HEIGHT, 0f)
            val hit = f.physics.queries.raycast(eye, chest(enemy), excludeBody = CharacterBodies.of(f.player))
            return hit?.gameObject === enemy
        }

        private fun chest(go: GameObject) = feet(go).add(0f, 1.2f, 0f)

        private fun spread() = (random.nextFloat() * 2f - 1f) * AIM_ERROR

        private fun fire(player: GameObject) {
            val holder = player.requireComponent<WeaponHolderComponent>()
            val inventory = player.requireComponent<InventoryComponent>().inventory
            val loaded = holder.magazines[WeaponSamples.PISTOL] ?: 0
            val spent = loaded + Ammo.reserve(inventory, WeaponSamples.AMMO_PISTOL) == 0
            if (holder.active == 0 && spent) holder.requestSwitch(1)
            holder.requestFire()
        }
    }

    @Test
    fun VaultTimeline_CrossesTheStartCover() {
        val states = LinkedHashSet<TraversalState>()
        var end = Vector3f()
        play(1.8f, RUN, ::withoutEnemies) { f ->
            states += f.traversal.state
            end = feet(f.player)
        }
        assertTrue(TraversalState.VAULT in states, "$states, ended at $end")
        assertTrue(end.z > -5.4f, "past the cover: $end")
    }

    @Test
    fun ClimbTimeline_ReachesThePlatform() {
        val states = LinkedHashSet<TraversalState>()
        var end = Vector3f()
        val start = { scene: Scene ->
            withoutEnemies(scene)
            scene.named(FpsArenaTemplate.PLAYER).requireComponent<Transform>().translation.set(0f, 0.05f, 5.5f)
            Unit
        }
        play(4f, CLIMB, start) { f ->
            states += f.traversal.state
            end = feet(f.player)
        }
        assertTrue(end.y > FpsArenaTemplate.PLATFORM_HEIGHT - 0.1f, "on the platform: $end, $states")
    }

    @Test
    fun ShotCrate_ShattersAndShotBarrel_Explodes() {
        val played = play(6f, "", ::withoutEnemies) { f ->
            val barrel = f.seconds > 3f
            val body = requireNotNull(CharacterBodies.of(f.player))
            if (barrel) CharacterBodies.place(body, Vector3f(5.6f, 0f, -11f), null, Vector3f())
            val prop = f.scene.findFirstByName(if (barrel) FpsArenaProps.barrelName(0) else FpsArenaProps.crateName(1))
            if (prop != null && f.number % 30 == 0) {
                aim(f, Vector3f(prop.requireComponent<Transform>().translation))
                f.player.requireComponent<WeaponHolderComponent>().requestFire()
            }
        }
        listOf(FpsArenaProps.crateName(1), FpsArenaProps.barrelName(0)).forEach { name ->
            assertTrue(played.fractured.any { it.target.name == name && it.pieces >= 4 }, name)
        }
    }

    @Test
    fun HeldGun_PointsWhereTheCameraLooks() {
        var worst = 0f
        play(3f, LOOK, ::withoutEnemies) { f ->
            val view = f.scene.named(FpsArenaTemplate.CAMERA).requireComponent<Transform>().orientation
            val looks = view.transformInverse(Vector3f(0f, 0f, -1f))
            val held = f.scene.named(WeaponModels.heldName(WeaponSamples.PISTOL))
            val gun = held.requireComponent<Transform>().worldMatrix
            val points = gun.transformDirection(Vector3f(0f, 0f, 1f))
            if (f.number >= DRAWN) worst = maxOf(worst, Math.toDegrees(looks.angle(points).toDouble()).toFloat())
        }
        assertTrue(worst < 5f, "$worst degrees off")
    }

    private companion object {
        const val FPS = 60
        const val DRAWN = 30
        const val REACTION = 0.7f
        const val SHOT_INTERVAL = 0.35f
        const val AIM_ERROR = 4f
        const val RUN = """{"frame": 20, "action": "sprint", "press": true}
{"frame": 20, "action": "moveY", "value": 1}"""
        const val CLIMB = """{"frame": 20, "action": "moveY", "value": 1}
{"frame": 110, "action": "jump", "press": true}
{"frame": 116, "action": "jump", "press": false}"""
        const val LOOK = """{"frame": 30, "action": "lookX", "value": 0.5}
{"frame": 90, "action": "lookX", "value": 0}
{"frame": 90, "action": "lookY", "value": 0.4}
{"frame": 130, "action": "lookY", "value": 0}"""

        fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

        fun feet(go: GameObject): Vector3f = Vector3f(requireNotNull(CharacterBodies.of(go)).getWorldPosition())
    }
}
