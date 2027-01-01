package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.animation.retarget.HumanoidBone
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.IkChainDef
import com.pafoid.skate.engine.ecs.components.IkChainKind
import com.pafoid.skate.engine.ecs.components.IkSetup
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** What is drawn at the end of a frame in which the target, the character or both moved. */
class IkMovingTargetTest {
    private val arm = IkChainDef(
        "Left hand", IkChainKind.LIMB,
        listOf(HumanoidBone.LEFT_UPPER_ARM, HumanoidBone.LEFT_LOWER_ARM, HumanoidBone.LEFT_HAND),
        target = "Grip", goal = "ledge", rampSeconds = 0f,
    )
    private val setup = IkSetup(mutableListOf(arm))
    private val skeleton = SkeletonComponent(SkeletonPose(TestHumanoid.skeleton()))
    private val hand = skeleton.pose.skeleton.getBoneByName("mixamorig:LeftHand").orFail().index
    private val gem = GameObject("Gem").addComponent(Transform())
    private val watch = GameObject("Watch").addComponent(Transform()).addComponent(BoneAttachment("leftHand"))
        .also { it.addChild(gem) }
    private val rider = GameObject("Rider").addComponent(Transform()).addComponent(skeleton)
        .addComponent(Animator()).addComponent(setup).also { it.addChild(watch) }
    private val atRest: Vector3f = rest()
    private val reach: Vector3f = rest().mul(0.7f, 1f, 1f).add(0f, -0.1f, 0.15f)
    private val grip = GameObject("Grip").addComponent(Transform(translation = Vector3f(reach)))
    private val sled = GameObject("Sled").addComponent(Transform()).also { it.addChild(grip) }

    private fun rest(): Vector3f = skeleton.pose.globalTransforms[hand].getTranslation(Vector3f())

    private fun drawnHand(): Vector3f = rider.requireComponent<Transform>().worldMatrix
        .transformPosition(skeleton.pose.globalTransforms[hand].getTranslation(Vector3f()))

    private fun drawn(go: GameObject): Vector3f =
        go.requireComponent<Transform>().worldMatrix.getTranslation(Vector3f())

    private class Mover(private val move: () -> Unit) : System() {
        override fun update(dt: Float) = move()
    }

    private fun play(move: () -> Unit): SystemManager = SystemManager().apply {
        listOf(TransformSystem(), IkSetupSystem(), AnimationSystem(), BoneAttachmentSystem(), Mover(move))
            .forEach(::addSystem)
        loadScene(Scene("s").apply { isRunning = true; addChild(sled); addChild(rider) })
    }

    private fun assertNear(expected: Vector3f, actual: Vector3f, what: String) =
        assertTrue(expected.distance(actual) < 0.01f, "$what is ${expected.distance(actual)} m off")

    @Test
    fun AHandOnABodyAt20MetresPerSecond_IsOnItInTheDrawnFrame() {
        val systems = play {
            listOf(sled, rider).forEach { it.requireComponent<Transform>().translation.z += SPEED * FRAME }
        }
        repeat(10) {
            systems.update(FRAME)
            assertNear(drawn(grip), drawnHand(), "frame $it: the hand")
            assertNear(drawn(grip), drawn(watch), "frame $it: what is attached to the hand")
            assertNear(drawn(grip), drawn(gem), "frame $it: what is under the attached object")
        }
        assertEquals(10 * SPEED * FRAME, drawn(sled).z, 1e-3f)
    }

    @Test
    fun AGoalInTheWorld_IsHeldByACharacterThatMoves() {
        val ledge = Vector3f(reach)
        val step = 0.02f
        setup.setGoal("ledge", ledge)
        val systems = play { rider.requireComponent<Transform>().translation.y += step }
        repeat(5) {
            systems.update(FRAME)
            assertNear(ledge, drawnHand(), "frame $it: the hand")
        }
    }

    @Test
    fun AHandThatLetsGo_IsBackInTheClipInTheSameFrame() {
        val systems = play {}
        systems.update(FRAME)
        assertNear(drawn(grip), drawnHand(), "the hand")

        grip.name = "Out of reach"
        systems.update(FRAME)
        assertNear(atRest, drawnHand(), "the free hand")
    }

    private companion object {
        const val SPEED = 20f
        const val FRAME = 1f / 60f
    }
}
