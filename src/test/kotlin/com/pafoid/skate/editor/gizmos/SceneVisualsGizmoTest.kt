package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.SpotLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.utils.Ray
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class SceneVisualsGizmoTest {
    private lateinit var debugRenderer: DebugRenderer
    private lateinit var gizmo: SceneVisualsGizmo
    private val camera = CameraComponent().apply {
        fov = 45f
        viewportHeight = 1080
        nearPlane = 0.1f
        farPlane = 100f
        zoom = 1f
        isOrthographic = false
    }

    @BeforeEach
    fun setUp() {
        debugRenderer = mockk(relaxed = true)
        gizmo = SceneVisualsGizmo(debugRenderer)
    }

    private fun cameraGo(scene: Scene, name: String, position: Vector3f, isDefault: Boolean = false): GameObject {
        val go = GameObject(name)
        val transform = Transform().apply { translation.set(position) }
        go.addComponent(transform)
        go.addComponent(CameraComponent().apply { this.isDefault = isDefault })
        go.requireComponent<Transform>().worldMatrix.identity().translate(position)
        scene.addChild(go)
        return go
    }

    private fun lightGo(scene: Scene, name: String, position: Vector3f, light: Component): GameObject {
        val go = GameObject(name)
        val transform = Transform().apply { translation.set(position) }
        go.addComponent(transform)
        when (light) {
            is PointLightComponent -> go.addComponent(light)
            is SpotLightComponent -> go.addComponent(light)
        }
        go.requireComponent<Transform>().worldMatrix.identity().translate(position)
        scene.addChild(go)
        return go
    }

    private fun plainGo(scene: Scene, name: String, position: Vector3f): GameObject {
        val go = GameObject(name)
        go.addComponent(Transform().apply { translation.set(position) })
        scene.addChild(go)
        return go
    }

    @Test
    fun SceneVisuals_DrawCameraIconOnlyWhenNotSelected() {
        val scene = Scene("MainScene")
        cameraGo(scene, "Camera", Vector3f(0f, 5f, 20f))
        scene.setSelection(emptyList())

        gizmo.draw(scene, camera, { _ -> 10f })

        verify(exactly = 7) { debugRenderer.addLine3D(any(), any(), any()) }
    }

    @Test
    fun SceneVisuals_DrawCameraFrustumWhenSelected() {
        val scene = Scene("MainScene")
        val camGo = cameraGo(scene, "Camera", Vector3f(0f, 5f, 20f))
        scene.selectedGameObject = camGo

        gizmo.draw(scene, camera, { _ -> 10f })

        verify(exactly = 19) { debugRenderer.addLine3D(any(), any(), any()) }
    }

    @Test
    fun SceneVisuals_DrawCameraFrustumForDefaultCameraWithoutSelection() {
        val scene = Scene("MainScene")
        cameraGo(scene, "Camera", Vector3f(0f, 5f, 20f), isDefault = true)
        scene.setSelection(emptyList())

        gizmo.draw(scene, camera, { _ -> 10f })

        verify(exactly = 19) { debugRenderer.addLine3D(any(), any(), any()) }
    }

    @Test
    fun SceneVisuals_CameraFrustum_HasTheViewportsAspect_NotTheOneTheSceneCameraLastHad() {
        val scene = Scene("MainScene")
        val go = cameraGo(scene, "Camera", Vector3f(), isDefault = true)
        go.getComponent<CameraComponent>()?.viewportWidth = 1080
        camera.viewportWidth = 2520
        val points = mutableListOf<Vector3f>()
        every { debugRenderer.addLine3D(capture(points), any(), any()) } answers { }

        gizmo.draw(scene, camera, { _ -> 10f })

        val frustum = points.takeLast(12)
        assertEquals(2520f / 1080f, frustum.maxOf { it.x } / frustum.maxOf { it.y }, 1e-3f)
    }

    @Test
    fun SceneVisuals_DrawsPointLightIconAndRangeWhenSelected() {
        val scene = Scene("MainScene")
        val lightGo = lightGo(scene, "Point", Vector3f(0f, 5f, 0f), PointLightComponent())

        gizmo.draw(scene, camera, { _ -> 10f })
        verify(exactly = 24) { debugRenderer.addLine3D(any(), any(), any()) }

        scene.selectedGameObject = lightGo
        gizmo.draw(scene, camera, { _ -> 10f })
        verify(exactly = 168) { debugRenderer.addLine3D(any(), any(), any()) }
    }

    @Test
    fun SceneVisuals_DrawsSpotLightArrowAndConeWhenSelected() {
        val scene = Scene("MainScene")
        val lightGo = lightGo(scene, "Spot", Vector3f(0f, 5f, 0f), SpotLightComponent())

        gizmo.draw(scene, camera, { _ -> 10f })
        verify(exactly = 29) { debugRenderer.addLine3D(any(), any(), any()) }

        scene.selectedGameObject = lightGo
        gizmo.draw(scene, camera, { _ -> 10f })
        verify(exactly = 110) { debugRenderer.addLine3D(any(), any(), any()) }
    }

    @Test
    fun SceneVisuals_DrawsTheSunArrowAtTheSunEntity_NotAtTheOrigin() {
        val scene = Scene("MainScene")
        scene.addChild(SceneSun.create().placed())
        val starts = mutableListOf<Vector3f>()
        io.mockk.every { debugRenderer.addLine3D(capture(starts), any(), any(), any()) } returns Unit

        gizmo.draw(scene, camera, { _ -> 1f })

        assertEquals(29, starts.size)
        assertTrue(starts.all { it.distance(SceneSun.DEFAULT_POSITION) < 6f }, "drawn at the sun, not at 0,0,0")
    }

    private fun GameObject.placed(): GameObject = apply {
        getComponent<Transform>()?.let { it.worldMatrix.translation(it.translation) }
    }

    @Test
    fun SceneVisuals_DefaultSceneHasNoLightVisualAtTheOrigin() {
        val scene = SceneSun.addDefaults(Scene("MainScene"))
        scene.children.forEach { it.placed() }
        val starts = mutableListOf<Vector3f>()
        io.mockk.every { debugRenderer.addLine3D(capture(starts), any(), any(), any()) } returns Unit

        gizmo.draw(scene, camera, { _ -> 1f })

        assertTrue(starts.isNotEmpty())
        assertTrue(starts.none { it.length() < 1f }, "nothing drawn at 0,0,0")
    }

    @Test
    fun SceneVisuals_DrawIgnoresGameObjectsWithoutCameraOrLight() {
        val scene = Scene("MainScene")
        plainGo(scene, "Plain", Vector3f(0f, 2f, 0f))

        gizmo.draw(scene, camera, { _ -> 10f })

        verify(exactly = 0) { debugRenderer.addLine3D(any(), any(), any()) }
    }

    @Test
    fun SceneVisuals_PickReturnsCameraAndLightUnderRay() {
        val scene = Scene("MainScene")
        val camGo = cameraGo(scene, "Camera", Vector3f(0f, 5f, 20f))
        val lightGo = lightGo(scene, "Point", Vector3f(0f, 5f, 0f), PointLightComponent())

        assertEquals(camGo, gizmo.pick(scene, Ray(Vector3f(0f, 5f, 21f), Vector3f(0f, 0f, -1f)), { _ -> 10f }))
        assertEquals(lightGo, gizmo.pick(scene, Ray(Vector3f(0f, 5f, 0f), Vector3f(0f, 0f, -1f)), { _ -> 10f }))
        assertNull(gizmo.pick(scene, Ray(Vector3f(50f, 5f, 0f), Vector3f(0f, 0f, -1f)), { _ -> 10f }))
    }

    @Test
    fun SceneVisuals_PickReturnsNearestLightWhenSeveral() {
        val scene = Scene("MainScene")
        val nearLight = lightGo(scene, "PointNear", Vector3f(0f, 5f, 0f), PointLightComponent())
        val farLight = lightGo(scene, "PointFar", Vector3f(0f, 5f, 30f), PointLightComponent())

        assertEquals(nearLight, gizmo.pick(scene, Ray(Vector3f(0f, 5f, 0f), Vector3f(0f, 0f, -1f)), { _ -> 10f }))
    }

    @Test
    fun SceneVisuals_PickPassesThroughLockedObjects_AndTheChildrenOfALockedOne() {
        val scene = Scene("MainScene")
        val lockedCamera = cameraGo(scene, "Locked camera", Vector3f(0f, 0f, 8f)).also { it.isLocked = true }
        val group = plainGo(scene, "Locked group", Vector3f()).also { it.isLocked = true }
        val inGroup = lightGo(scene, "In group", Vector3f(0f, 0f, 4f), PointLightComponent())
        scene.removeChild(inGroup)
        group.addChild(inGroup)
        val behind = lightGo(scene, "Behind", Vector3f(), PointLightComponent())
        val ray = Ray(Vector3f(0f, 0f, 10f), Vector3f(0f, 0f, -1f))

        assertEquals(behind, gizmo.pick(scene, ray, { _ -> 1f }))
        lockedCamera.isLocked = false
        assertEquals(lockedCamera, gizmo.pick(scene, ray, { _ -> 1f }))
    }

    @Test
    fun SceneVisuals_HiddenDrawsNothingAndDoesNotPick() {
        val scene = Scene("MainScene")
        cameraGo(scene, "Camera", Vector3f(0f, 5f, 20f))

        gizmo.visible = false
        gizmo.draw(scene, camera, { _ -> 10f })
        verify(exactly = 0) { debugRenderer.addLine3D(any(), any(), any()) }
        assertNull(gizmo.pick(scene, Ray(Vector3f(0f, 5f, 21f), Vector3f(0f, 0f, -1f)), { _ -> 10f }))
    }

    @Test
    fun SceneVisuals_LightIconFollowsLightColorLive() {
        val scene = Scene("MainScene")
        val light = PointLightComponent()
        light.color.set(0.2f, 0.4f, 1f)
        lightGo(scene, "Point", Vector3f(0f, 5f, 0f), light)

        gizmo.draw(scene, camera, { _ -> 10f })
        verify(exactly = 24) { debugRenderer.addLine3D(any(), any(), Vector3f(0.2f, 0.4f, 1f)) }

        light.color.set(1f, 0f, 0f)
        gizmo.draw(scene, camera, { _ -> 10f })
        verify(exactly = 24) { debugRenderer.addLine3D(any(), any(), Vector3f(1f, 0f, 0f)) }
    }

    @Test
    fun SceneVisuals_SelectedLightKeepsItsTintAndArrowUsesIt() {
        val scene = Scene("MainScene")
        val light = SpotLightComponent()
        light.color.set(0f, 1f, 0f)
        scene.selectedGameObject = lightGo(scene, "Spot", Vector3f(0f, 5f, 0f), light)

        gizmo.draw(scene, camera, { _ -> 10f })

        verify(exactly = 29) { debugRenderer.addLine3D(any(), any(), Vector3f(0f, 1f, 0f)) }
    }

    @Test
    fun SceneVisuals_DirectionalLightIconUsesHdrColorScaledIntoRange() {
        val scene = Scene("MainScene")
        scene.addChild(SceneSun.create(DirectionalLightComponent().apply { color.set(2f, 1f, 0f) }))

        gizmo.draw(scene, camera, { _ -> 10f })

        verify(exactly = 29) { debugRenderer.addLine3D(any(), any(), Vector3f(1f, 0.5f, 0f)) }
    }

    @Test
    fun SceneVisuals_IconsLieInTheGivenViewPlane() {
        val scene = Scene("MainScene")
        lightGo(scene, "Point", Vector3f(0f, 5f, 0f), PointLightComponent())
        val basis = EditorVisuals.viewBasis(Vector3f(25f, 60f, 0f))
        val starts = mutableListOf<Vector3f>()
        val ends = mutableListOf<Vector3f>()
        io.mockk.every { debugRenderer.addLine3D(capture(starts), capture(ends), any(), any()) } returns Unit

        gizmo.draw(scene, camera, { _ -> 1f }, basis)

        (starts + ends).forEach { p ->
            assertEquals(0f, Vector3f(p).sub(0f, 5f, 0f).dot(basis.forward), 1e-5f)
        }
    }
}
