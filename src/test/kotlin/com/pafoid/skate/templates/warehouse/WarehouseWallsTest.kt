package com.pafoid.skate.templates.warehouse

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.CameraProbe
import com.pafoid.skate.engine.ecs.systems.FollowCameraSystem
import com.pafoid.skate.engine.ecs.systems.PhysicsSystem
import com.pafoid.skate.engine.gameplay.camera.CameraSettings
import com.pafoid.skate.engine.gameplay.camera.StaticCeilings
import com.pafoid.skate.engine.gameplay.skate.input.ControlSchemes
import com.pafoid.skate.engine.gameplay.skate.input.MainSceneInputRig
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.listeners.GamepadConstants
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.templates.warehouse.WarehouseLayout.DOOR
import com.pafoid.skate.templates.warehouse.WarehouseLayout.HALL
import com.pafoid.skate.templates.warehouse.WarehouseLayout.YARD
import io.mockk.mockk
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.atan2

class WarehouseWallsTest {

    private class Push(val wall: String, val room: Area, val x: Float, val z: Float, val dx: Float, val dz: Float)

    private val pushes = listOf(
        Push("hall north", HALL, 8f, 21f, 0f, 1f),
        Push("hall north-east corner", HALL, 19f, 18f, 0.7f, 0.7f),
        Push("hall east", HALL, 18f, 14f, 1f, 0f),
        Push("hall west", HALL, -30f, -15f, -1f, 0f),
        Push("hall south, east of the door", HALL, 18f, -18f, 0f, -1f),
        Push("hall south, west of the door", HALL, -26f, -17f, 0f, -1f),
        Push("yard west", YARD, -17.5f, -33f, -1f, 0f),
        Push("yard south", YARD, 2f, -37f, 0f, -1f),
        Push("yard east", YARD, 11f, -28f, 1f, 0f),
        Push("yard north-east corner", YARD, 12f, -23f, 0.7f, 0.7f),
        Push("yard north, west of the door", YARD, -17f, -23f, 0f, 1f),
    )

    private fun rig(use: (MainSceneInputRig) -> Unit) =
        MainSceneInputRig(InputScheme.GAMEPAD, ControlSchemes.DEFAULT).use(use)

    private fun MainSceneInputRig.put(x: Float, z: Float, dx: Float, dz: Float) {
        placeAt(x, z)
        body.setRotation(Quaternionf().rotationY(atan2(dx, dz)))
        idle(20)
    }

    private fun gap(room: Area, p: Vector3f) =
        minOf(p.x - room.west, room.east - p.x, p.z - room.south, room.north - p.z)

    private fun MainSceneInputRig.assertHeld(push: Push, how: String) {
        assertTrue(gap(push.room, position) > 0f && position.y in -0.2f..2.5f, "$how through ${push.wall}: $position")
    }

    @Test
    fun Warehouse_TheSkaterWalkingStraight_KeepsFacingAhead() = rig { rig ->
        rig.put(0f, 0f, 0f, 1f)
        repeat(180) {
            rig.frames(1) { left.set(0f, -1f) }
            assertEquals(0f, rig.yaw, 0.02f, "turned while walking straight, at ${rig.position}")
        }
        assertTrue(rig.position.z > 5f, "the skater walks: ${rig.position}")
    }

    @Test
    fun Warehouse_TheSkaterRunningAtEachWall_StaysIn() = rig { rig ->
        pushes.forEach { push ->
            rig.put(push.x, push.z, push.dx, push.dz)
            var closest = Float.MAX_VALUE
            repeat(150) { i ->
                rig.frames(1) {
                    left.set(push.dx, -push.dz)
                    if (i % 45 == 40) buttons += GamepadConstants.BUTTON_A
                }
                rig.assertHeld(push, "on foot")
                closest = minOf(closest, gap(push.room, rig.position))
            }
            assertTrue(closest < 1f, "the skater reaches ${push.wall}: $closest m away")
        }
    }

    @Test
    fun Warehouse_TheBoardRiddenFastIntoEachWall_StaysIn() = rig { rig ->
        pushes.forEach { push ->
            rig.skater.mounted = true
            rig.put(push.x, push.z, push.dx, push.dz)
            var closest = Float.MAX_VALUE
            repeat(90) { i ->
                if (i % 30 == 0) rig.body.linearVelocity = Vector3f(push.dx, 0f, push.dz).mul(FAST)
                rig.idle()
                rig.assertHeld(push, "on the board")
                closest = minOf(closest, gap(push.room, rig.position))
            }
            assertTrue(closest < 1f, "the board reaches ${push.wall}: $closest m away")
            rig.skater.mounted = false
            rig.idle(30)
        }
    }

    @Test
    fun Warehouse_TheSkaterWalksAndRidesThroughTheDoor_AndBack() = rig { rig ->
        fun cross(riding: Boolean) {
            for ((from, toward) in listOf(-15f to -1f, -26f to 1f)) {
                rig.skater.mounted = riding
                rig.put(LANE_X, from, 0f, toward)
                repeat(240) { i ->
                    if (riding && i == 0) rig.body.linearVelocity = Vector3f(0f, 0f, 6f * toward)
                    rig.frames(1) { if (!riding) left.set(0f, -toward) }
                    assertEquals(0f, rig.position.y, 0.12f, "flat across the threshold: ${rig.position}")
                    if ((rig.position.z - from) * toward > 9f) return@repeat
                }
                val travelled = (rig.position.z - from) * toward
                assertTrue(travelled > 7f, "riding $riding from z $from: went $travelled m to ${rig.position}")
            }
        }
        cross(riding = false)
        cross(riding = true)
    }

    @Test
    fun Warehouse_TheFollowCameraPassesTheDoor_WithoutAJumpOrAWallInBetween() {
        listOf(LANE_X, DOOR.east - 0.6f, DOOR.west + 0.6f).forEach { x ->
            follow(Vector3f(x, 0f, -8f), Vector3f(x, 0f, -36f))
            follow(Vector3f(x, 0f, -36f), Vector3f(x, 0f, -8f))
        }
    }

    @Test
    fun Warehouse_TheFollowCameraStaysInside_WhenTheSkaterStandsAgainstAWall() {
        follow(Vector3f(-26f, 0f, -19.6f), Vector3f(-26f, 0f, -12f))
        follow(Vector3f(20.6f, 0f, 15f), Vector3f(15f, 0f, 15f))
        follow(Vector3f(-19.6f, 0f, -33f), Vector3f(-10f, 0f, -33f))
        follow(Vector3f(2f, 0f, -39.6f), Vector3f(2f, 0f, -30f))
    }

    private fun follow(from: Vector3f, to: Vector3f) {
        NativeLibraryLoader().loadNativeLibrary()
        val debug = mockk<DebugRenderer>(relaxed = true)
        val world = BulletPhysics3D(debug)
        try {
            val scene = Scene("Hall")
            val warehouse = Warehouse("")
            scene.addChild(warehouse.hall())
            scene.addChild(warehouse.yard())
            val way = Vector3f(to).sub(from).normalize()
            val at = Vector3f(from)
            val yaw = Math.toDegrees(atan2(way.x, way.z).toDouble()).toFloat()
            val transform = Transform(Vector3f(from), rotation = Vector3f(0f, yaw, 0f))
            scene.addChild(GameObject("Skater").addComponent(transform))
            val eyeTransform = Transform()
            val follow = FollowCameraComponent().also(warehouse::keepCameraInside)
            scene.addChild(GameObject("Camera").addComponent(eyeTransform).addComponent(follow))
            val physics = PhysicsSystem(debug, physics3d = world)
            val camera = FollowCameraSystem(
                CameraProbe(physics::sphereCast), playerSettings = { CameraSettings.DEFAULT },
                ceilings = StaticCeilings(physics.groundQueries),
            )
            physics.init(scene)
            camera.init(scene)
            scene.isRunning = true
            physics.fixedUpdate(DT)

            var last: Vector3f? = null
            while (at.distance(to) > SPEED * DT) {
                transform.translation.set(at)
                camera.update(DT)
                val eye = Vector3f(eyeTransform.translation)
                val rooms = listOf(HALL, YARD).any { it.contains(eye.x, eye.z) }
                val doorway = eye.x in DOOR.west..DOOR.east && eye.z in YARD.south..HALL.north
                assertTrue(rooms || doorway, "camera out at $eye")
                val head = Vector3f(at).add(0f, 1.2f, 0f)
                assertEquals(null, world.raycast(eye, head)?.gameObject?.name, "skater at $at hidden from $eye")
                last?.let { assertTrue(eye.distance(it) < MAX_STEP, "camera jumps from $it to $eye, skater at $at") }
                last = eye
                at.fma(SPEED * DT, way)
            }
        } finally {
            world.destroy()
        }
    }

    private companion object {
        const val DT = 1f / 60f
        const val SPEED = 6f
        const val FAST = 12f
        const val MAX_STEP = 0.35f
        const val LANE_X = 3f
    }
}
