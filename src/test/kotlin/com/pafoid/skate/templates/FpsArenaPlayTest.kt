package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.events.AttackResolved
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsHit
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

class FpsArenaPlayTest {
    private var dir: File? = null
    private var opened: EditorSession? = null

    private fun open(backend: PhysicsBackend): EditorSession {
        val folder = createTempDirectory("skate-fps-play").toFile().also { dir = it }
        val session = emptyHeadlessEditorSession { _, _ -> }.also { opened = it }
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "FpsPlay")
            put("folder", folder.path)
            put("template", FpsArenaTemplate.ID)
            put("physicsBackend", backend.name)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        return session
    }

    @AfterEach
    fun close() {
        opened?.close()
        dir?.let { runCatching { it.deleteRecursively() } }
    }

    private class Result(val moved: Float, val blows: Int, val landed: Int, val bones: Int)

    private fun playRusher(
        backend: PhysicsBackend,
        seconds: Int,
        eachFrame: (PhysicsSystem, GameObject) -> Unit = { _, _ -> },
        edit: (Scene, GameObject) -> Unit,
    ): Result {
        val session = open(backend)
        val serializer = session.engine.serializer
        val scene = ScenePlaySnapshot.capture(session.scene(FpsArenaTemplate.SCENE_NAME), serializer).decode(serializer)
        val name = FpsArenaTemplate.enemyName(1, 0)
        scene.children.filter { it.name.startsWith("Enemy_") && it.name != name }.forEach { scene.removeChild(it) }
        edit(scene, scene.named(name))

        val host = session.playEngine()
        val attacks = ArrayList<AttackResolved>()
        val listener: (AttackResolved) -> Unit = { attacks += it }
        host.engine.eventSystem.subscribe(listener)
        val start = Vector3f()
        val end = Vector3f()
        var bones = 0
        val frames = seconds * FRAMES_PER_SECOND
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            ScenePlayer(1f / FRAMES_PER_SECOND).play(world, frames) { frame ->
                val rusher = requireNotNull(host.engine.sceneManager.currentScene).named(name)
                if (frame == SETTLED_FRAME) start.set(positionOf(rusher))
                if (frame >= SETTLED_FRAME) {
                    eachFrame(requireNotNull(host.engine.systemManager.getSystem<PhysicsSystem>()), rusher)
                }
                if (frame == frames) {
                    end.set(positionOf(rusher))
                    bones = rusher.requireComponent<RagdollComponent>().boneBodies.size
                }
            }
        }
        host.engine.eventSystem.unsubscribe(AttackResolved::class, listener)
        assertEquals(emptyList<Any>(), played.scriptErrors)
        assertEquals(backend, requireNotNull(host.engine.systemManager.getSystem<PhysicsSystem>()).backend)
        val blows = attacks.filter { it.request.attacker?.name == name }
        val landed = blows.count { blow -> blow.targets.any { it.name == FpsArenaTemplate.PLAYER } }
        return Result(hypot(end.x - start.x, end.z - start.z), blows.size, landed, bones)
    }

    private fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

    private fun positionOf(go: GameObject): Vector3f = requireNotNull(CharacterBodies.of(go)).getWorldPosition()

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun Rusher_LandsItsBlowsOnAStillPlayer(backend: PhysicsBackend) {
        val result = playRusher(backend, seconds = 20) { scene, _ ->
            val health = scene.named(FpsArenaTemplate.PLAYER).requireComponent<HealthComponent>()
            health.max = 10_000f
            health.current = health.max
        }
        assertTrue(result.bones > 10, "the enemy has its ragdoll bones: ${result.bones}")
        assertTrue(result.blows >= 5, "${result.blows} blows, moved ${result.moved} m")
        assertTrue(result.landed >= result.blows * 0.8f, "${result.landed} of ${result.blows} blows landed")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun EnemyWithoutAi_IsNotMovedByItsOwnRagdoll(backend: PhysicsBackend) {
        val result = playRusher(backend, seconds = 4) { _, rusher ->
            rusher.requireComponent<AiComponent>().enabled = false
        }
        assertTrue(result.bones > 10, "the enemy has its ragdoll bones: ${result.bones}")
        assertTrue(result.moved < 0.05f, "moved ${result.moved} m in 3 s")
    }

    @ParameterizedTest
    @EnumSource(PhysicsBackend::class, names = ["BULLET", "JOLT"])
    fun RayAtABoneOutsideTheCapsule_MeetsTheEnemy(backend: PhysicsBackend) {
        val hits = ArrayList<PhysicsHit?>()
        val aimAtLimbs = { physics: PhysicsSystem, rusher: GameObject ->
            val at = positionOf(rusher)
            val radius = rusher.requireComponent<CharacterBody3D>().radius
            rusher.requireComponent<RagdollComponent>().boneBodies.values.map { it.getLocation(Vector3f()) }
                .filter { hypot(it.x - at.x, it.z - at.z) > radius + CLEAR_OF_CAPSULE }
                .mapTo(hits) { physics.queries.raycast(Vector3f(it).add(0f, 1f, 0f), it) }
            Unit
        }
        playRusher(backend, seconds = 6, eachFrame = aimAtLimbs) { _, _ -> }
        assertTrue(hits.isNotEmpty(), "a running or punching enemy reaches out of its capsule")
        val expected = setOf(FpsArenaTemplate.enemyName(1, 0), FpsArenaTemplate.PLAYER)
        val others = hits.filter { it?.gameObject?.name !in expected }
        assertEquals(emptyList<Any>(), others.map { "$it" }, "${hits.size} rays")
        assertTrue(hits.any { it?.part != null }, "met by a bone")
    }

    private companion object {
        const val FRAMES_PER_SECOND = 60
        const val SETTLED_FRAME = 60
        const val CLEAR_OF_CAPSULE = 0.03f
    }
}
