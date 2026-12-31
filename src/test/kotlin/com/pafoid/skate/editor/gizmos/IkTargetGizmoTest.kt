package com.pafoid.skate.editor.gizmos

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.ik.IkPreset
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.IkTarget
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.utils.Ray
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.mockk
import io.mockk.verify
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class IkTargetGizmoTest {
    private val pose = SkeletonPose(TestHumanoid.skeleton()).also { SkeletonMath.buildSkinMatrices(it, Array(it.skeleton.boneCount) { Matrix4f() }) }
    private val target = GameObject("Left foot target").addComponent(Transform()).addComponent(IkTarget())
        .also { it.requireComponent<Transform>().worldMatrix.translation(0.1f, 0.2f, 0.3f) }
    private val hero = GameObject("Hero").addComponent(Transform()).addComponent(SkeletonComponent(pose))
        .addComponent(IkSetup(IkPreset.HUMANOID_WALKER.chains.toMutableList())).also { it.addChild(target) }
    private val scene = Scene("s").apply { addChild(hero); addChild(GameObject("Free").addComponent(Transform()).addComponent(IkTarget())) }

    @Test
    fun Gizmo_FindsTargets_AndPicksTheOneUnderTheRay() {
        assertEquals(listOf("Left foot target", "Free"), ikTargets(scene).map { it.name })
        val gizmo = IkTargetGizmo(mockk(relaxed = true))
        assertSame(target, gizmo.pick(scene, Ray(Vector3f(0.1f, 0.2f, 5f), Vector3f(0f, 0f, -1f)), { 0.1f }))
        assertNull(gizmo.pick(scene, Ray(Vector3f(3f, 3f, 5f), Vector3f(0f, 0f, -1f)), { 0.1f }))
        hero.isLocked = true
        assertNull(gizmo.pick(scene, Ray(Vector3f(0.1f, 0.2f, 5f), Vector3f(0f, 0f, -1f)), { 0.1f }), "locked")
        hero.isLocked = false
        gizmo.visible = false
        assertNull(gizmo.pick(scene, Ray(Vector3f(0.1f, 0.2f, 5f), Vector3f(0f, 0f, -1f)), { 0.1f }))
    }

    @Test
    fun Gizmo_SelectedTargetHighlightsItsChain_FromTheHipToTheTarget() {
        val chains = chainsDrivenBy(scene, target)
        val segments = chains.single()
        assertEquals(3, segments.size, "upper leg > lower leg > foot, then foot > target")
        assertEquals(Vector3f(0.1f, 0.95f, 0f), segments.first().a)
        assertEquals(Vector3f(0.1f, 0.2f, 0.3f), segments.last().b)

        val renderer = mockk<DebugRenderer>(relaxed = true)
        scene.selectedGameObject = target
        IkTargetGizmo(renderer).draw(scene) { 0.1f }
        val sphere = EditorVisuals.rangeSphere(Vector3f(), 1f, 16).size
        verify(exactly = sphere + 3) { renderer.addLine3D(any(), any(), Vector3f(1f, 1f, 1f)) }
    }

    @Test
    fun Gizmo_TargetsOfOneName_ShowOnlyTheChainThatReachesForThem() {
        val chain = IkPreset.HUMANOID_WALKER.chains.first { it.target.isNotEmpty() }
        val sleds = List(2) { i ->
            val rider = GameObject("Rider").addComponent(Transform()).addComponent(SkeletonComponent(pose))
                .addComponent(IkSetup(mutableListOf(chain)))
            val grip = GameObject(chain.target).addComponent(Transform()).addComponent(IkTarget())
            rider.requireComponent<Transform>().worldMatrix.translation(i * 10f, 0f, 0f)
            GameObject("Sled $i").apply { listOf(rider, grip).forEach(::addChild) }
        }
        val both = Scene("s").apply { sleds.forEach(::addChild) }

        val drawn = chainsDrivenBy(both, sleds[1].children.last()).single()
        assertEquals(10.1f, drawn.first().a.x, 1e-4f, "the second rider's leg")
    }

    @Test
    fun Tripod_FollowsTheRotation() {
        val axes = tripod(Vector3f(1f, 0f, 0f), Quaternionf().rotateY(Math.toRadians(90.0).toFloat()), 2f)
        assertEquals(3, axes.size)
        assertEquals(1f, axes[0].b.x, 1e-5f)
        assertEquals(-2f, axes[0].b.z, 1e-5f)
    }
}
