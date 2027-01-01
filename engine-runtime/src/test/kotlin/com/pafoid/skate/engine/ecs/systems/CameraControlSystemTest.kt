package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FreeFlyCameraComponent
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.input.ActionInputReader
import com.pafoid.skate.engine.input.FakeRawInput
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.terrain.TerrainRecipe
import com.pafoid.skate.engine.ui.UICanvasComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val DT = 1f / 60f
private const val SECOND = 60
private const val TOLERANCE = 1e-2f
private const val TRIGGER_REST = -1f

class CameraControlSystemTest {
    private val pad = FakeRawInput()
    private var typing = false
    private val transform = Transform(Vector3f())
    private val menu = UICanvasComponent(visible = false, modal = true)
    private val scene = Scene("Fly").apply {
        val fly = FreeFlyCameraComponent(speed = 10f, fastMultiplier = 4f, stickLookSpeed = 90f)
        addChild(GameObject("Camera").addComponent(transform).addComponent(fly))
        addChild(GameObject("Menu").addComponent(menu))
        isRunning = true
    }
    private val system = CameraControlSystem(ReaderFlyInputSource(ActionInputReader(pad), typing = { typing }))
        .also { it.init(scene) }

    init {
        rest()
    }

    private fun rest() {
        pad.releaseAll()
        pad.axes[GamepadConstants.AXIS_LEFT_TRIGGER] = TRIGGER_REST
        pad.axes[GamepadConstants.AXIS_RIGHT_TRIGGER] = TRIGGER_REST
    }

    private fun flyWith(axis: Int, value: Float): Vector3f {
        rest()
        pad.axes[axis] = value
        return flySecond()
    }

    private fun flySecond(): Vector3f {
        transform.translation.set(0f)
        repeat(SECOND) { system.update(DT) }
        return transform.translation
    }

    private fun assertAt(x: Float, y: Float, z: Float, actual: Vector3f) =
        assertTrue(actual.distance(x, y, z) < TOLERANCE, "expected ($x, $y, $z), was $actual")

    @Test
    fun Gamepad_LeftStickFlies_TriggersGoUpAndDown_AndLbIsFast() {
        assertAt(0f, 0f, -10f, flyWith(GamepadConstants.AXIS_LEFT_Y, -1f))
        assertAt(10f, 0f, 0f, flyWith(GamepadConstants.AXIS_LEFT_X, 1f))
        assertAt(0f, 10f, 0f, flyWith(GamepadConstants.AXIS_RIGHT_TRIGGER, 1f))
        assertAt(0f, -10f, 0f, flyWith(GamepadConstants.AXIS_LEFT_TRIGGER, 1f))
        pad.buttons += GamepadConstants.BUTTON_LB
        assertAt(0f, -40f, 0f, flySecond())
    }

    @Test
    fun Gamepad_RightStickTurnsRightAndDown_AndTheLeftStickThenFliesThatWay() {
        flyWith(GamepadConstants.AXIS_RIGHT_Y, 1f)
        assertEquals(89f, transform.rotation.x, TOLERANCE, "90 degrees down, held at the limit")
        transform.rotation.set(0f)
        flyWith(GamepadConstants.AXIS_RIGHT_X, 1f)
        assertEquals(90f, transform.rotation.y, TOLERANCE)
        assertAt(10f, 0f, 0f, flyWith(GamepadConstants.AXIS_LEFT_Y, -1f))
    }

    @Test
    fun Gamepad_AtRestWithStickDrift_LeavesTheCameraStill() {
        pad.axes[GamepadConstants.AXIS_RIGHT_X] = 0.08f
        assertAt(0f, 0f, 0f, flyWith(GamepadConstants.AXIS_LEFT_X, 0.1f))
        assertEquals(Vector3f(), transform.rotation)
    }

    @Test
    fun Gamepad_InAMenuOrOnTheOnScreenKeyboard_DoesNotFlyTheCamera() {
        menu.visible = true
        assertAt(0f, 0f, 0f, flyWith(GamepadConstants.AXIS_LEFT_Y, -1f))
        menu.visible = false
        typing = true
        assertAt(0f, 0f, 0f, flySecond())
        typing = false
        assertAt(0f, 0f, -10f, flySecond())
    }

    @Test
    fun OverAMovedTerrain_ACameraInAMovedParent_StopsAtTheClearance_AndZeroLetsItThrough() {
        val terrain = TerrainComponent(sizeMetres = 256f, recipe = TerrainRecipe())
        terrain.runtime.ensureBuilt(terrain.key(1L))
        val ground = checkNotNull(terrain.runtime.heightField).heightAt(-100f, 0f) + 30f
        val camera = Transform(Vector3f(0f, 10f, 0f))
        val fly = FreeFlyCameraComponent(speed = 100f, groundClearance = 3f)
        val rig = GameObject("Rig").addComponent(Transform(Vector3f(0f, 25f, 0f)))
        rig.addChild(GameObject("Camera").addComponent(camera).addComponent(fly))
        val world = Scene("Ground").apply {
            addChild(rig)
            addChild(GameObject("Terrain").addComponent(Transform(Vector3f(100f, 30f, 0f))).addComponent(terrain))
            isRunning = true
        }
        val down = CameraControlSystem { FlyInput(up = -1f) }.also { it.init(world) }
        repeat(SECOND) { down.update(DT) }
        assertEquals(ground + 3f, camera.translation.y + 25f, TOLERANCE)
        fly.groundClearance = 0f
        repeat(SECOND) { down.update(DT) }
        assertTrue(camera.translation.y + 25f < ground - 50f)
    }
}
