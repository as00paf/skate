package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.HeadlessPlayEngine
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.audio.WeaponAudioConfig
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.events.HitEvent
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class FpsArenaEnemySoundsTest {
    private val folder: File = createTempDirectory("skate-fps-sounds").toFile()
    private val session: EditorSession = emptyHeadlessEditorSession { _, _ -> }
    private val clips = mutableListOf<String>()
    private val al = FakeAudioBackend()

    @AfterEach
    fun close() {
        session.close()
        folder.deleteRecursively()
    }

    private class Sound(val set: String, val at: Vector3f)

    private fun audioOf(host: HeadlessPlayEngine): AudioSystem {
        val logger = mockk<LoggerService>(relaxed = true)
        val assets = mockk<AssetsManager>(relaxed = true)
        every { assets.getSound(any()) } answers {
            val path = firstArg<String>()
            if (path !in clips) clips += path
            SoundBuffer(path).apply { bufferId = FIRST_BUFFER + clips.indexOf(path) }
        }
        val defaults = EngineDefaultResolver()
        return AudioSystem(
            AudioEngine(logger, al.backend), logger, assets, host.engine.cameraManager,
            eventSystem = host.engine.eventSystem, localPath = { defaults.resolve(it)?.path ?: it },
        )
    }

    private fun fileOf(source: FakeAudioBackend.Source) = File(clips[source.buffer - FIRST_BUFFER])

    private fun endClips(frame: Int, started: Map<Int, Int>) =
        started.filterValues { frame - it >= CLIP_FRAMES }.keys.filter { it in al.sources }.forEach(al.sourceApi::stop)

    private fun startedSince(before: Set<Int>): List<Sound> = al.sources.values.filter { it.id !in before }
        .map { Sound(fileOf(it).nameWithoutExtension.substringBeforeLast('_'), it.position) }

    private fun createdScene(): Scene {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "FpsSounds")
            put("folder", folder.path)
            put("template", FpsArenaTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        val serializer = session.engine.serializer
        val saved = ScenePlaySnapshot.capture(session.scene(FpsArenaTemplate.SCENE_NAME), serializer)
        return saved.decode(serializer).also {
            it.startArenaAtOnce()
            val health = checkNotNull(it.findFirstByName(FpsArenaTemplate.PLAYER)).requireComponent<HealthComponent>()
            health.max = 10_000f
            health.current = health.max
        }
    }

    @Test
    fun RushersAndShooters_AreHeardWhereTheyAttack_WithinTheVoiceBudget() {
        val scene = createdScene()
        val host = session.playEngine()
        val audio = audioOf(host)
        val expected = mutableListOf<Sound>()
        val startFrames = mutableMapOf<Int, Int>()
        val heardSets = mutableSetOf<String>()
        host.engine.eventSystem.subscribe<AttackRequest> {
            expected += Sound(if (it.kind == AttackKind.MELEE) "swing" else "shot", Vector3f(it.origin))
        }
        host.engine.eventSystem.subscribe<HitEvent> {
            val attack = it.attack ?: return@subscribe
            val set = when {
                it.target.getComponent<DestructibleComponent>() != null -> "impact_"
                attack.kind == AttackKind.MELEE -> "punch"
                else -> "impact_body"
            }
            expected += Sound(set, Vector3f(it.point))
        }
        val budget = with(WeaponAudioConfig()) {
            shot.maxVoices + handling.maxVoices + impact.maxVoices + explosion.maxVoices
        }
        val frames = SECONDS * FRAMES_PER_SECOND
        host.play(scene.name, ScenePlaySnapshot.capture(scene, session.engine.serializer)) { world ->
            ScenePlayer(1f / FRAMES_PER_SECOND).play(world, frames) { frame ->
                if (frame == 0) {
                    audio.init(checkNotNull(host.engine.sceneManager.currentScene))
                    return@play
                }
                endClips(frame, startFrames)
                val before = al.sources.keys.toSet()
                audio.update(1f / FRAMES_PER_SECOND)
                val started = startedSince(before)
                (al.sources.keys - before).forEach { startFrames[it] = frame }
                expected.forEach { sound ->
                    val same = started.filter { it.set.startsWith(sound.set) }
                    assertTrue(
                        same.any { it.at.distance(sound.at) < NEAR },
                        "frame $frame: ${sound.set} at ${sound.at}, started at ${same.map { it.at }}",
                    )
                    heardSets += sound.set
                }
                expected.clear()
                val voices = al.sources.values.count { fileOf(it).parentFile.name == "Weapons" }
                assertTrue(voices <= budget, "frame $frame: $voices voices of $budget")
            }
        }
        assertTrue(heardSets.containsAll(listOf("swing", "punch", "shot")), "$heardSets")
    }

    private companion object {
        const val FIRST_BUFFER = 100
        const val FRAMES_PER_SECOND = 60
        const val SECONDS = 20
        const val CLIP_FRAMES = 30
        const val NEAR = 1e-3f
    }
}
