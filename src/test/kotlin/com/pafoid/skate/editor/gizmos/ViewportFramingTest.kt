package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.editor.data.EditorInputState
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.asin
import kotlin.math.sqrt

class ViewportFramingTest {
    private val transforms = TransformSystem()

    /** A unit cube model (corners at +-1): bounding sphere at the origin, radius sqrt(3). */
    private val cube = `3dModel`(mesh = listOf(MeshPart(vertices = floatArrayOf(-1f, -1f, -1f, 1f, 1f, 1f))))

    private fun box(name: String, at: Vector3f, model: `3dModel`? = cube) = GameObject(name).apply {
        addComponent(Transform(Vector3f(at)))
        if (model != null) addComponent(RenderComponent(model = model))
    }

    private fun bounds(scene: Scene) = ViewportFraming.sceneBounds(scene, transforms::updateTransform)

    @Test
    fun SceneBounds_CoverEveryVisibleRenderable() {
        val scene = Scene("S").apply {
            addChild(box("A", Vector3f(-100f, 0f, 0f)))
            addChild(box("B", Vector3f(100f, 0f, 0f)))
        }

        val b = bounds(scene).orFail()

        assertEquals(0f, b.center.x, 1e-3f)
        assertEquals(100f + sqrt(3f), b.radius, 1e-3f)
    }

    @Test
    fun SceneBounds_FollowParentTransforms() {
        val parent = box("Parent", Vector3f(50f, 0f, 0f), model = null)
        parent.addChild(box("Child", Vector3f(0f, 10f, 0f)))
        val scene = Scene("S").apply { addChild(parent) }

        val b = bounds(scene).orFail()

        assertEquals(50f, b.center.x, 1e-3f)
        assertEquals(10f, b.center.y, 1e-3f)
    }

    @Test
    fun SceneBounds_SkipHiddenAndDisabledObjectsAndTheirChildren() {
        val hidden = box("Hidden", Vector3f(1000f, 0f, 0f)).apply {
            isVisible = false
            addChild(box("UnderHidden", Vector3f(0f, 0f, 1000f)))
        }
        val disabled = box("Disabled", Vector3f(-1000f, 0f, 0f)).apply { isEnabled = false }
        val offRenderer = box("OffRenderer", Vector3f(0f, 1000f, 0f))
        offRenderer.requireComponent<RenderComponent>().enabled = false
        val scene = Scene("S").apply {
            addChild(box("Shown", Vector3f(0f, 0f, 0f)))
            addChild(hidden)
            addChild(disabled)
            addChild(offRenderer)
        }

        val b = bounds(scene).orFail()

        assertEquals(0f, b.center.length(), 1e-3f)
        assertEquals(sqrt(3f), b.radius, 1e-3f)
    }

    @Test
    fun SceneBounds_LeaveOutAGroundFarLargerThanTheLevel() {
        val valley = `3dModel`(mesh = listOf(MeshPart(vertices = floatArrayOf(-2000f, 0f, -2000f, 2000f, 0f, 2000f))))
        val scene = Scene("S").apply {
            addChild(box("Valley", Vector3f(), model = valley))
            addChild(box("Start", Vector3f(0f, 50f, 0f)))
            addChild(box("Finish", Vector3f(0f, 0f, -300f)))
        }

        val b = bounds(scene).orFail()

        assertTrue(b.radius < 200f, "radius ${b.radius}")
        assertEquals(-150f, b.center.z, 1f)
    }

    @Test
    fun WithoutBackdrops_KeepsComparableSpheresAndTheLastOne() {
        val a = FrameBounds(Vector3f(0f, 0f, 0f), 10f)
        val b = FrameBounds(Vector3f(30f, 0f, 0f), 20f)
        assertEquals(2, ViewportFraming.withoutBackdrops(listOf(a, b)).size)

        val ground = FrameBounds(Vector3f(), 5000f)
        assertEquals(listOf(b, a), ViewportFraming.withoutBackdrops(listOf(a, ground, b)))
        assertEquals(listOf(ground), ViewportFraming.withoutBackdrops(listOf(ground)))
    }

    @Test
    fun SceneBounds_NullWhenNothingRenders() {
        val scene = Scene("S").apply {
            addChild(box("Empty", Vector3f(), model = null))
            addChild(box("NoVertices", Vector3f(), model = `3dModel`()))
        }

        assertNull(bounds(scene))
    }

    @Test
    fun Pose_FitsTheSphereAlongTheGivenDirection() {
        val b = FrameBounds(Vector3f(10f, 0f, 0f), 100f)
        val direction = Vector3f(0f, -1f, -1f).normalize()

        val pose = ViewportFraming.pose(b, direction, fovDegrees = 60f, aspect = 16f / 9f, farPlane = 1000f)

        val toCenter = Vector3f(b.center).sub(pose.position)
        assertEquals(1f, toCenter.normalize(Vector3f()).dot(direction), 1e-4f)
        // The sphere's angular half-size from the camera fits half the vertical field of view.
        val halfAngle = Math.toDegrees(asin(b.radius / toCenter.length()).toDouble())
        assertTrue(halfAngle < 30.0, "half angle $halfAngle")
        assertTrue(halfAngle > 20.0, "not too far: half angle $halfAngle")
        assertEquals(b.center, pose.target)
    }

    @Test
    fun Pose_UsesTheNarrowerHorizontalFovInAPortraitViewport() {
        val b = FrameBounds(Vector3f(), 10f)
        val landscape = ViewportFraming.pose(b, Vector3f(0f, 0f, -1f), 60f, aspect = 2f, farPlane = 1000f)
        val portrait = ViewportFraming.pose(b, Vector3f(0f, 0f, -1f), 60f, aspect = 0.5f, farPlane = 1000f)

        assertTrue(portrait.position.length() > landscape.position.length() * 1.5f)
    }

    @Test
    fun Pose_PushesTheFarPlaneBehindALargeScene() {
        // Bluebird-sized: a 600 m run.
        val back = Vector3f(0f, 0f, -1f)
        val big = ViewportFraming.pose(FrameBounds(Vector3f(), 320f), back, 45f, 16f / 9f, farPlane = 1000f)
        val small = ViewportFraming.pose(FrameBounds(Vector3f(), 1f), back, 45f, 16f / 9f, farPlane = 1000f)

        assertTrue(big.farPlane > big.position.length() + 320f)
        assertEquals(1000f, small.farPlane)
    }

    @Test
    fun Union_OfOneSphereIsThatSphere() {
        val u = ViewportFraming.union(listOf(FrameBounds(Vector3f(1f, 2f, 3f), 4f))).orFail()

        assertEquals(Vector3f(1f, 2f, 3f), u.center)
        assertEquals(4f, u.radius, 1e-5f)
        assertNull(ViewportFraming.union(emptyList()))
    }

    @Test
    fun OrthoZoom_FitsTheSphereInTheShorterSide() {
        val zoom = ViewportFraming.orthoZoom(FrameBounds(Vector3f(), 50f), width = 1920, height = 1080)

        // Half the viewport height in world units holds the radius.
        assertTrue(1080 * zoom / 2f >= 50f)
    }

    @Test
    fun EditorCameraFrame_LooksAlongTheDirectionAndReachesTheBack() {
        val camera = EditorCamera(mockk<Engine>(relaxed = true), EditorInputState())
        camera.camera.fov = 45f
        val b = FrameBounds(Vector3f(0f, 0f, -300f), 320f)

        camera.frame(b, ViewportFraming.DEFAULT_DIRECTION)

        val forward = EditorVisuals.viewBasis(camera.transform.rotation).forward
        assertEquals(1f, forward.dot(ViewportFraming.DEFAULT_DIRECTION), 1e-3f)
        assertTrue(camera.camera.farPlane > camera.transform.translation.distance(b.center) + b.radius)
        assertFalse(camera.camera.isOrthographic)
    }

    @Test
    fun EditorCameraFrameAll_LeavesTheCameraWhenNothingRenders() {
        val camera = EditorCamera(mockk<Engine>(relaxed = true), EditorInputState())
        val before = Vector3f(camera.transform.translation)

        assertFalse(camera.frameAll(Scene("Empty")))
        assertEquals(before, camera.transform.translation)
    }
}
