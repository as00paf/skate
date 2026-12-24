package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPickupComponent
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.requireComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.hypot

class FpsArenaDeathTest {
    private var dir: File? = null
    private var opened: EditorSession? = null

    @AfterEach
    fun close() {
        opened?.close()
        dir?.let { runCatching { it.deleteRecursively() } }
    }

    private fun open(backend: PhysicsBackend): EditorSession {
        val folder = createTempDirectory("skate-fps-death").toFile().also { dir = it }
        val session = emptyHeadlessEditorSession { _, _ -> }.also { opened = it }
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "FpsDeath")
            put("folder", folder.path)
            put("template", FpsArenaTemplate.ID)
            put("physicsBackend", backend.name)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        return session
    }

    private class Playing(val engine: Engine) {
        val world: Scene get() = requireNotNull(engine.sceneManager.currentScene)
        val player: GameObject get() = world.named(FpsArenaTemplate.PLAYER)
        val enemy: GameObject get() = world.named(ENEMY)

        fun kill(go: GameObject) = engine.eventSystem.publish(HitEvent(null, go, DEADLY))
    }

    private fun EditorSession.run(input: String, frames: Int, enemyAt: Vector3f, onFrame: Playing.(Int) -> Unit) {
        val serializer = engine.serializer
        val scene = ScenePlaySnapshot.capture(scene(FpsArenaTemplate.SCENE_NAME), serializer).decode(serializer)
        scene.children.filter { it.name.startsWith("Enemy_") && it.name != ENEMY }.forEach { scene.removeChild(it) }
        scene.removeChild(scene.named(FpsArenaTemplate.START_COVER))
        val enemy = scene.named(ENEMY)
        enemy.requireComponent<AiComponent>().tuning = AI_ASLEEP
        enemy.requireComponent<Transform>().translation.set(enemyAt)

        val host = playEngine()
        val playing = Playing(host.engine)
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            ScenePlayer(1f / FRAMES_PER_SECOND, InputTimeline.parse(input)).play(world, frames) { playing.onFrame(it) }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun DeadPlayer_WithInputsHeld_StaysWhereItDied_FiresNothing_AndDropsItsWeapon(backend: PhysicsBackend) {
        val died = Vector3f()
        var speed = 0f
        var drift = 0f
        var shots = 0
        var shotsAlive = 0
        var eyes = 0f
        var dropped: WeaponPickupComponent? = null
        var owned = emptyList<String>()
        val input = """
            {"frame": 3, "action": "${FpsArenaTemplate.NEXT_ACTION}", "tap": true}
            {"frame": 10, "action": "${CharacterActions.MOVE_Y}", "value": 1}
            {"frame": 10, "action": "${CharacterActions.SPRINT}", "press": true}
            {"frame": 10, "action": "${FpsArenaTemplate.FIRE_ACTION}", "press": true}
        """.trimIndent()
        open(backend).run(input, frames = 240, enemyAt = ASIDE) { frame ->
            if (frame == 0) engine.eventSystem.subscribe<WeaponFired> { shots++ }
            if (frame < DEATH_FRAME) return@run
            val at = player.at()
            if (frame == DEATH_FRAME) {
                speed = requireNotNull(CharacterBodies.of(player)).linearVelocity.length()
                died.set(at)
                shotsAlive = shots
                kill(player)
            }
            drift = maxOf(drift, at.flatDistance(died))
            if (frame == 240) {
                eyes = world.named(FpsArenaTemplate.CAMERA).requireComponent<Transform>().translation.y - at.y
                dropped = world.children.mapNotNull { it.getComponent<WeaponPickupComponent>() }
                    .singleOrNull { it.loadedRounds >= 0 }
                owned = player.requireComponent<WeaponHolderComponent>().weapons.toList()
            }
        }
        assertTrue(speed > 6f, "it was running: $speed m/s")
        assertTrue(shotsAlive > 3, "it was firing: $shotsAlive shots")
        assertTrue(drift < 0.1f, "moved $drift m after its death")
        assertEquals(shotsAlive, shots, "shots after its death")
        assertEquals(WeaponSamples.RIFLE, dropped?.weaponId)
        assertEquals(30 - shotsAlive, dropped?.loadedRounds)
        assertEquals(listOf(WeaponSamples.PISTOL), owned)
        assertTrue(eyes < 0.4f, "the camera is $eyes m above the feet")
    }

    private class Walk(val length: Float, val slide: Float, val limp: Boolean)

    private fun EditorSession.walk(enemyAt: Vector3f): Walk {
        val start = Vector3f()
        val stopped = Vector3f()
        var walk = Walk(0f, 0f, false)
        val input = """
            {"frame": $WALK_FRAME, "action": "${CharacterActions.MOVE_Y}", "value": 1}
            {"frame": ${WALK_FRAME + 120}, "action": "${CharacterActions.MOVE_Y}", "value": 0}
        """.trimIndent()
        run(input, frames = WALK_FRAME + 200, enemyAt = enemyAt) { frame ->
            when (frame) {
                30 -> kill(enemy)
                WALK_FRAME -> start.set(player.at())
                WALK_FRAME + 140 -> stopped.set(player.at())
                WALK_FRAME + 200 -> walk = Walk(
                    stopped.flatDistance(start), player.at().flatDistance(stopped),
                    enemy.requireComponent<RagdollComponent>().state == RagdollState.RAGDOLL,
                )
            }
        }
        return walk
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Corpse_DoesNotSlowOrPushAWalker(backend: PhysicsBackend) {
        val session = open(backend)
        val free = session.walk(ASIDE)
        val through = session.walk(Vector3f(0.1f, 0.05f, -9.5f))
        assertTrue(free.limp && through.limp, "the enemy lies limp")
        assertTrue(free.length > 3f, "walked ${free.length} m")
        assertEquals(free.length, through.length, 0.02f, "metres walked through the corpse")
        assertTrue(through.slide < 0.01f, "slid ${through.slide} m after the walk")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun PushedPlayer_StopsOnceThePushEnds(backend: PhysicsBackend) {
        val pushed = Vector3f()
        var slide = 0f
        open(backend).run("", frames = 180, enemyAt = ASIDE) { frame ->
            if (frame == 60) {
                pushed.set(player.at())
                requireNotNull(CharacterBodies.of(player)).linearVelocity = Vector3f(0.9f, 0f, 0f)
            }
            if (frame == 180) slide = player.at().flatDistance(pushed)
        }
        assertTrue(slide < 0.05f, "slid $slide m in 2 s")
    }

    private companion object {
        const val FRAMES_PER_SECOND = 60
        const val DEATH_FRAME = 60
        const val WALK_FRAME = 120
        const val DEADLY = 1000f
        val ENEMY = FpsArenaTemplate.enemyName(1, 0)
        val ASIDE = Vector3f(-12f, 0.05f, 12f)
        val AI_ASLEEP = FpsArenaTemplate.RUSHER_PROFILE.copy(sightRange = 0f, hearing = false, wanderRadius = 0f)

        fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

        fun GameObject.at(): Vector3f = requireNotNull(CharacterBodies.of(this)).getWorldPosition()

        fun Vector3f.flatDistance(other: Vector3f) = hypot(x - other.x, z - other.z)
    }
}
