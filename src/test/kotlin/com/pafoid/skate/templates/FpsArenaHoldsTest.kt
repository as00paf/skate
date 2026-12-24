package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.animation.hold.HandShape
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPoseComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputTimeline
import com.pafoid.skate.engine.requireComponent
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class FpsArenaHoldsTest {
    private var farthest = 0f
    private val shown = HashMap<Int, List<String>>()
    private val shapes = HashMap<Int, HandShape>()
    private val wrists = HashMap<Int, Vector3f>()
    private var guard = Float.MAX_VALUE

    private fun Scene.named(name: String): GameObject = findFirstByName(name) ?: error("no $name")

    private fun EditorSession.play(
        folder: File, weapons: List<String>, input: String, frames: Int, each: (Int, Scene) -> Unit,
    ) {
        val created = ProjectLifecycleOps.create.invoke(this, buildJsonObject {
            put("name", "FpsHolds")
            put("folder", folder.path)
            put("template", FpsArenaTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
        val serializer = engine.serializer
        val scene = ScenePlaySnapshot.capture(scene(FpsArenaTemplate.SCENE_NAME), serializer).decode(serializer)
        scene.children.filter { it.name.startsWith("Enemy_") }.forEach { scene.removeChild(it) }
        scene.named(FpsArenaTemplate.PLAYER).requireComponent<WeaponHolderComponent>().weapons.apply {
            clear()
            addAll(weapons)
        }
        val host = playEngine()
        val played = host.play(scene.name, ScenePlaySnapshot.capture(scene, serializer)) { world ->
            ScenePlayer(1f / 60f, InputTimeline.parse(input)).play(world, frames) { frame ->
                if (frame > 1) each(frame, requireNotNull(host.engine.sceneManager.currentScene))
            }
        }
        assertEquals(emptyList<Any>(), played.scriptErrors)
    }

    private fun played(weapons: List<String>, input: String, frames: Int, each: (Int, Scene) -> Unit) {
        val folder = createTempDirectory("skate-fps-holds").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            session.play(folder, weapons, input, frames, each)
        } finally {
            session.close()
            folder.deleteRecursively()
        }
    }

    private fun watch(frame: Int, scene: Scene) {
        val arms = scene.named(WeaponSamples.ARMS)
        val hold = arms.requireComponent<WeaponPoseComponent>().hold
        val pose = arms.requireComponent<SkeletonComponent>().pose
        val guns = arms.children.filter { it.isVisible && it.getComponent<HeldWeaponComponent>() != null }
        shown[frame] = guns.map { it.requireComponent<HeldWeaponComponent>().weaponId }
        shapes[frame] = hold.mainShape
        val right = requireNotNull(hold.palm(pose.skeleton, pose.globalTransforms, CarrySide.RIGHT)).position
        val left = requireNotNull(hold.palm(pose.skeleton, pose.globalTransforms, CarrySide.LEFT)).position
        val eye = requireNotNull(hold.restEye(pose.skeleton))
        wrists[frame] = Vector3f(right).sub(eye)
        guard = minOf(guard, Vector3f(left).sub(eye).z)
        val gun = guns.singleOrNull() ?: return
        val inArms = gun.requireComponent<Transform>().localMatrixIn(arms)
        farthest = maxOf(farthest, inArms.transformPosition(Vector3f(hold.main.position)).distance(right))
        farthest = maxOf(farthest, inArms.transformPosition(Vector3f(hold.support.position)).distance(left))
    }

    private fun Transform.localMatrixIn(parent: GameObject) =
        parent.requireComponent<Transform>().worldMatrix.invert(Matrix4f()).mul(worldMatrix)

    @Test
    fun PistolAndRifle_HandsStayOnTheGun_ThroughAimFireAndReload_AndTheSwitchChangesThePose() {
        played(listOf(WeaponSamples.PISTOL, WeaponSamples.RIFLE), INPUT, LAST_FRAME, ::watch)
        assertTrue(farthest < 0.02f, "$farthest m off the grips")
        assertEquals(listOf(WeaponSamples.PISTOL), shown[SWITCH_FRAME - 10])
        assertEquals(listOf(WeaponSamples.RIFLE), shown[SWITCH_FRAME + 60])
        val apart = wrists.getValue(SWITCH_FRAME - 1).distance(wrists.getValue(SWITCH_FRAME + 60))
        assertTrue(apart > 0.05f, "the hand moved $apart m")
        assertNotEquals(HandShape.FIST, shapes[LAST_FRAME - 1])
    }

    @Test
    fun EveryWeapon_ShowsItsOwnModel_InHand() {
        val weapons = WeaponSamples.weaponSet().weapons.map { it.id }
        val seen = LinkedHashMap<String, String>()
        played(weapons, "", weapons.size * TURN) { frame, scene ->
            val holder = scene.named(FpsArenaTemplate.PLAYER).requireComponent<WeaponHolderComponent>()
            if (frame % TURN == 2) holder.requestSwitch(frame / TURN)
            if (frame % TURN == TURN - 1) {
                val guns = scene.named(WeaponSamples.ARMS).children.filter { it.isVisible }
                val gun = guns.singleOrNull { it.getComponent<HeldWeaponComponent>() != null }
                val model = gun?.requireComponent<RenderComponent>()?.model
                seen[weapons[frame / TURN]] = "${gun?.name} ${model?.let { File(it.path).name }}"
            }
        }
        val expected = weapons.associateWith { id ->
            "${WeaponModels.heldName(id)} ${WeaponModels.model("", id)?.let { File(it.path).name }}"
        }
        assertEquals(expected, seen)
    }

    @Test
    fun NoWeapon_PutsBothFistsUp() {
        played(emptyList(), "", 60, ::watch)
        assertEquals(emptyList<String>(), shown[59])
        assertEquals(HandShape.FIST, shapes[59])
        assertTrue(guard > 0.2f && wrists.getValue(59).z > 0.2f, "in front of the eyes")
    }

    private companion object {
        const val SWITCH_FRAME = 300
        const val LAST_FRAME = 600
        const val TURN = 80

        private fun drill(from: Int) = """
            {"frame": $from, "action": "${FpsArenaTemplate.AIM_ACTION}", "press": true}
            {"frame": ${from + 40}, "action": "${FpsArenaTemplate.FIRE_ACTION}", "tap": true}
            {"frame": ${from + 60}, "action": "${FpsArenaTemplate.FIRE_ACTION}", "tap": true}
            {"frame": ${from + 80}, "action": "${FpsArenaTemplate.AIM_ACTION}", "press": false}
            {"frame": ${from + 90}, "action": "${FpsArenaTemplate.FIRE_ACTION}", "tap": true}
            {"frame": ${from + 110}, "action": "${FpsArenaTemplate.RELOAD_ACTION}", "tap": true}
        """

        val INPUT = """
            ${drill(30)}
            {"frame": $SWITCH_FRAME, "action": "${FpsArenaTemplate.NEXT_ACTION}", "tap": true}
            ${drill(370)}
        """.trimIndent().lines().filter { it.isNotBlank() }.joinToString("\n") { it.trim() }
    }
}
