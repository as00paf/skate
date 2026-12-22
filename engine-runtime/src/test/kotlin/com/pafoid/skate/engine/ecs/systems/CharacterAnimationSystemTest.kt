package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.animation.procedural.HumanoidPoseDef
import com.pafoid.skate.engine.animation.procedural.PoseKeyDef
import com.pafoid.skate.engine.animation.procedural.ProceduralClipDef
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.ComponentRegistry
import com.pafoid.skate.engine.ecs.components.DEFAULT_CLIP_BLEND
import com.pafoid.skate.engine.ecs.components.characterAnimationOf
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CharacterAnimationSystemTest {

    private fun animator() = Animator(
        animations = listOf("idle", "walking", "ride").map { Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList(),
    )

    private fun frame(animation: CharacterAnimationComponent, animator: Animator?, state: String, clip: String?, mount: MountRequest = MountRequest.NONE) {
        animation.request(CharacterMotion(state, animation = clip, mount = mount))
        CharacterAnimationDriver.apply(animation, animator)
    }

    @Test
    fun Apply_StateChangePlaysTheClipWithItsBlendTime() {
        val animator = animator()
        val animation = CharacterAnimationComponent(blendTimes = mapOf("walking" to 0.5f))
        frame(animation, animator, "IDLE", "idle")
        assertEquals("idle", animator.currentAnimation?.name)
        assertEquals(DEFAULT_CLIP_BLEND, animator.blendDuration, "no entry: the default crossfade")

        frame(animation, animator, "WALK", "walking")
        assertEquals("walking", animator.currentAnimation?.name)
        assertEquals(0.5f, animator.blendDuration)
        assertEquals("WALK", animation.state)
        assertFalse(animation.pending, "applied once")
    }

    @Test
    fun Apply_ClipRateReachesTheAnimatorAndResetsWithTheNextRequest() {
        val animator = animator()
        val animation = CharacterAnimationComponent()
        animation.request(CharacterMotion("WALK", animation = "walking", animationRate = 0.4f))
        CharacterAnimationDriver.apply(animation, animator)
        assertEquals(0.4f, animator.playbackSpeed)

        frame(animation, animator, "IDLE", "idle")
        assertEquals(1f, animator.playbackSpeed)
    }

    @Test
    fun Apply_SameStateDoesNotRequestAgain_AMountChangeDoes() {
        val animator = animator()
        val animation = CharacterAnimationComponent()
        frame(animation, animator, "IDLE", "idle")
        animator.play(animator.animations.single { it.name == "ride" }) // something else took over the clip
        frame(animation, animator, "IDLE", "idle")
        assertEquals("ride", animator.currentAnimation?.name, "same state: no new request")

        frame(animation, animator, "IDLE", "idle", MountRequest.MOUNT)
        assertEquals("idle", animator.currentAnimation?.name, "getting on swaps clip sets even with the same state name")
        assertFalse(animation.remount)
    }

    /** States `a` and `b`, fade 1 s. */
    private fun controlled(): Animator {
        val pose = mapOf("x" to ProceduralClipDef(listOf(PoseKeyDef(0f, HumanoidPoseDef()))))
        val asset = AnimationControllerAsset(
            "c", "a", listOf(StateDef("a", "x"), StateDef("b", "x")),
            listOf(TransitionDef(null, "b", listOf(TransitionCondition("b", ConditionOp.TRUE)), duration = 1f)),
            poses = pose,
        )
        return Animator().also { it.useController(asset, TestHumanoid.skeleton()) }
    }

    @Test
    fun Apply_WithAController_CopiesTheFloatsAndBlendTimes_AndRequestsTheState() {
        val animator = controlled()
        val animation = CharacterAnimationComponent(blendTimes = mapOf("b" to 0.25f))
        animation.request(CharacterMotion("RIDE", animation = "b"))
        animation.setFloat("speed", 3f)
        CharacterAnimationDriver.apply(animation, animator)

        val machine = animator.stateMachine.orFail()
        assertEquals(3f, machine.parameters.getFloat("speed"))
        assertEquals(mapOf("b" to 0.25f), machine.blendOverrides)
        assertTrue(machine.parameters.getBool("b"), "the clip is a controller request")
    }

    @Test
    fun Apply_BoolsStayAcrossRequests_TriggersGoOutOnce_EvenWithoutARequest() {
        val animator = controlled()
        val parameters = animator.stateMachine.orFail().parameters
        val animation = CharacterAnimationComponent()
        animation.setBool("aim", true)
        animation.trigger("fire")
        CharacterAnimationDriver.apply(animation, animator)
        assertTrue(parameters.getBool("aim"))
        assertTrue(parameters.hasTrigger("fire"), "no request this frame: still sent")
        assertTrue(animation.triggers.isEmpty(), "sent once")

        parameters.consumeTrigger("fire")
        parameters.setBool("aim", false)
        animation.request(CharacterMotion("A", animation = "a"))
        CharacterAnimationDriver.apply(animation, animator)
        assertTrue(parameters.getBool("aim"), "a request does not clear the held bool")
        assertFalse(parameters.hasTrigger("fire"))

        animation.trigger("hit")
        CharacterAnimationDriver.apply(animation, null)
        assertTrue(animation.triggers.isEmpty(), "no animator: dropped, not queued")
        animation.setBool("aim", true)
        animation.reset()
        assertTrue(animation.bools.isEmpty())
    }

    @Test
    fun Apply_WithoutAnAnimatorStillRemembersTheState_WithoutARequestDoesNothing() {
        val animation = CharacterAnimationComponent()
        frame(animation, null, "WALK", "walking")
        assertEquals("WALK", animation.state)

        val animator = animator()
        CharacterAnimationDriver.apply(animation, animator)
        assertNull(animator.currentAnimation, "no pending request")
    }

    @Test
    fun Request_ClearsLastFramesParameters() {
        val animation = CharacterAnimationComponent()
        animation.request(CharacterMotion("A"))
        animation.setFloat("speed", 1f)
        animation.request(CharacterMotion("A"))
        assertTrue(animation.floats.isEmpty())
    }

    @Test
    fun System_AppliesPendingRequestsInPlayOnly_AndSkipsADisabledComponent() {
        val scene = Scene("test")
        val animator = animator()
        val animation = CharacterAnimationComponent()
        scene.addChild(GameObject("Walker").addComponent(animator).addComponent(animation))
        val manager = SystemManager().apply { addSystem(CharacterAnimationSystem()); start(); loadScene(scene) }

        animation.request(CharacterMotion("WALK", animation = "walking"))
        manager.update(1f / 60f)
        assertNull(animator.currentAnimation, "edit mode: not driven")

        scene.isRunning = true
        animation.enabled = false
        manager.update(1f / 60f)
        assertNull(animator.currentAnimation, "disabled")

        animation.enabled = true
        manager.update(1f / 60f)
        assertEquals("walking", animator.currentAnimation?.name)
    }

    @Test
    fun System_RunsAfterTheStateSystemsAndBeforeTheAnimationSystem() {
        val cameras = mockk<CameraManager>(relaxed = true)
        val animation = CharacterAnimationSystem()
        val animate = AnimationSystem()
        val order = SystemOrdering.resolve(
            listOf(animate, animation, LocomotionSystem(cameras), SkateStateSystem(cameras)),
        )
        val at = order.indexOf(animation)
        assertTrue(order.indexOfFirst { it is LocomotionSystem } < at)
        assertTrue(order.indexOfFirst { it is SkateStateSystem } < at)
        assertTrue(order.indexOf(animate) > at)
    }

    @Test
    fun Component_SavesItsBlendTimesOnly_AndIsRegistered() {
        val animation = CharacterAnimationComponent(blendTimes = mapOf("push" to 0.4f))
        animation.request(CharacterMotion("PUSH", animation = "push"))
        animation.setFloat("speed", 2f)
        val json = Serializer().json
        val back = json.decodeFromString(Component.serializer(), json.encodeToString(Component.serializer(), animation)) as CharacterAnimationComponent
        assertEquals(mapOf("push" to 0.4f), back.blendTimes)
        assertEquals("", back.requestedState)
        assertTrue(back.floats.isEmpty())

        assertTrue(ComponentRegistry.isRegistered(CharacterAnimationComponent::class))
        val created = ComponentRegistry.entry(CharacterAnimationComponent::class)?.create?.invoke()
        assertTrue(created is CharacterAnimationComponent)
    }

    @Test
    fun Of_AddsTheComponentOnce() {
        val go = GameObject("Walker")
        val first = characterAnimationOf(go)
        assertSame(first, characterAnimationOf(go))
        assertSame(first, go.getComponent<CharacterAnimationComponent>())
    }

    @Test
    fun Reset_ClearsTheRuntimeState() {
        val animation = CharacterAnimationComponent(blendTimes = mapOf("a" to 1f))
        animation.request(CharacterMotion("A", animation = "a", mount = MountRequest.MOUNT))
        animation.setFloat("speed", 1f)
        CharacterAnimationDriver.apply(animation, null)
        animation.reset()
        assertEquals("", animation.state)
        assertFalse(animation.pending || animation.remount)
        assertTrue(animation.floats.isEmpty())
        assertEquals(mapOf("a" to 1f), animation.blendTimes)
    }
}
