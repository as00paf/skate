package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.weapons.WeaponFired
import com.pafoid.skate.engine.gameplay.weapons.WeaponImpact
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.tan

class FpsArenaAimTest {
    private val fov = HashMap<Int, Float>()
    private val hip = ArrayList<Float>()
    private val aimed = ArrayList<Float>()
    private val impacts = ArrayList<Vector3f>()
    private var frameNow = 0
    private var aimedSpeed = 0f
    private var highestTrauma = 0f
    private var lastTrauma = -1f

    private fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

    private fun recordShot(shot: WeaponFired) {
        val offAim = impacts.map { Math.toDegrees(Vector3f(it).sub(shot.origin).angle(shot.direction).toDouble()) }
        (if (frameNow < AIM_FRAME) hip else aimed) += offAim.map { it.toFloat() }
        impacts.clear()
    }

    private fun EditorSession.play(folder: File) {
        val created = ProjectLifecycleOps.create.invoke(this, buildJsonObject {
            put("name", "FpsAim")
            put("folder", folder.path)
            put("template", FpsArenaTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        val serializer = engine.serializer
        val scene = ScenePlaySnapshot.capture(scene(FpsArenaTemplate.SCENE_NAME), serializer).decode(serializer)
        scene.children.filter { it.name.startsWith("Enemy_") }.forEach { scene.removeChild(it) }
        val host = playEngine()
        val events = host.engine.eventSystem
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            ScenePlayer(1f / 60f, InputTimeline.parse(INPUT)).play(world, LAST_FRAME) { frame ->
                frameNow = frame
                if (frame == 0) {
                    events.subscribe<WeaponImpact> { impacts += Vector3f(it.point) }
                    events.subscribe<WeaponFired>(::recordShot)
                }
                val now = requireNotNull(host.engine.sceneManager.currentScene)
                val player = requireNotNull(CharacterBodies.of(now.named(FpsArenaTemplate.PLAYER)))
                val camera = now.named(FpsArenaTemplate.CAMERA)
                val trauma = camera.requireComponent<FirstPersonCameraComponent>().state.trauma
                fov[frame] = camera.requireComponent<CameraComponent>().fov
                if (frame == RELEASE_FRAME - 1) aimedSpeed = player.linearVelocity.length()
                if (frame == BLAST_FRAME) {
                    val point = player.getWorldPosition().add(5f, 0f, 0f)
                    events.publish(Exploded(null, null, point, Vector3f(0f, 1f, 0f), "", 4f))
                }
                highestTrauma = maxOf(highestTrauma, trauma)
                lastTrauma = trauma
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
    }

    private fun magnification(frame: Int): Double {
        fun half(degrees: Float) = tan(Math.toRadians(degrees / 2.0))
        return half(fov.getValue(0)) / half(fov.getValue(frame))
    }

    @Test
    fun Rifle_Aimed_ZoomsInItsTime_ShootsStraighter_SlowsTheWalk_AndABlastShakesTheView() {
        val folder = createTempDirectory("skate-fps-aim").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            session.play(folder)
        } finally {
            session.close()
            folder.deleteRecursively()
        }
        val aim = WeaponSamples.weaponSet().weapons.single { it.id == WeaponSamples.RIFLE }.aim
        val aimFrames = (aim.seconds * 60).toInt() + 2
        assertTrue(magnification(AIM_FRAME + aimFrames / 2) in 1.2..1.7, "on its way: ${magnification(AIM_FRAME + 8)}")
        assertEquals(aim.zoom.toDouble(), magnification(AIM_FRAME + aimFrames), 1e-3)
        assertEquals(1.0, magnification(RELEASE_FRAME + aimFrames), 1e-6)
        assertTrue(hip.size >= 8 && aimed.size >= 8, "${hip.size} and ${aimed.size} shots")
        assertTrue(hip.max() > 0.6f, "from the hip: $hip")
        assertTrue(aimed.max() < 0.35f, "aimed: $aimed")
        assertTrue(aimedSpeed in 0.5f..2f, "walks at $aimedSpeed m/s while aiming")
        assertTrue(highestTrauma > 0.5f, "shaken: $highestTrauma")
        assertEquals(0f, lastTrauma, "still again")
    }

    private companion object {
        const val AIM_FRAME = 120
        const val RELEASE_FRAME = 240
        const val BLAST_FRAME = 270
        const val LAST_FRAME = 360
        val INPUT = """
            {"frame": 3, "action": "${FpsArenaTemplate.NEXT_ACTION}", "tap": true}
            {"frame": 40, "action": "${FpsArenaTemplate.FIRE_ACTION}", "press": true}
            {"frame": 100, "action": "${FpsArenaTemplate.FIRE_ACTION}", "press": false}
            {"frame": $AIM_FRAME, "action": "${FpsArenaTemplate.AIM_ACTION}", "press": true}
            {"frame": 140, "action": "${FpsArenaTemplate.FIRE_ACTION}", "press": true}
            {"frame": 200, "action": "${FpsArenaTemplate.FIRE_ACTION}", "press": false}
            {"frame": 200, "action": "${CharacterActions.MOVE_Y}", "value": 1}
            {"frame": 200, "action": "${CharacterActions.SPRINT}", "press": true}
            {"frame": $RELEASE_FRAME, "action": "${FpsArenaTemplate.AIM_ACTION}", "press": false}
            {"frame": $RELEASE_FRAME, "action": "${CharacterActions.MOVE_Y}", "value": 0}
            {"frame": $RELEASE_FRAME, "action": "${CharacterActions.SPRINT}", "press": false}
        """.trimIndent()
    }
}
