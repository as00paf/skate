package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.AnimationVisibility
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.animation.ik.IkPass
import com.pafoid.skate.engine.animation.ik.IkSolvers
import com.pafoid.skate.engine.animation.procedural.HumanoidPoseDef
import com.pafoid.skate.engine.animation.procedural.PoseKeyDef
import com.pafoid.skate.engine.animation.procedural.ProceduralClipDef
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.CharacterMotion
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Every camera looks away, the case in which the level of detail skips updates. */
class FirstPoseTest {
    private val dt = 1f / 60f

    private object LooksAway : AnimationVisibility {
        override fun isVisible(center: Vector3f, radius: Float) = false
    }

    /** Asks for the walk every frame, as a character controller does. */
    private class Walks : System() {
        override val runsBefore = listOf(CharacterAnimationSystem::class)
        private val walkers = query(CharacterAnimationComponent::class)
        override fun update(dt: Float) = walkers.forEach {
            it.requireComponent<CharacterAnimationComponent>().request(CharacterMotion("WALK", animation = "walk"))
        }
    }

    private class SpawnsLate : System() {
        override val phase = SystemPhase.LATE_UPDATE
        var spawn: GameObject? = null
        override fun update(dt: Float) {
            spawn?.let(scene::addChild)
            spawn = null
        }
    }

    private val late = SpawnsLate()
    private val systems = SystemManager().apply {
        addSystem(late)
        addSystem(Walks())
        addSystem(CharacterAnimationSystem())
        addSystem(AnimationSystem(LooksAway).also { it.playing = { true } })
        start()
    }

    private fun held(armDown: Float) =
        ProceduralClipDef(listOf(PoseKeyDef(0f, HumanoidPoseDef(armDownDeg = armDown))))

    private fun character(): GameObject {
        val skeleton = TestHumanoid.skeleton()
        val asset = AnimationControllerAsset(
            "c", "idle", listOf(StateDef("idle", "low"), StateDef("walk", "mid")),
            listOf(TransitionDef(null, "walk", listOf(TransitionCondition("walk", ConditionOp.TRUE)), duration = 0.4f)),
            poses = mapOf("low" to held(IDLE_ARMS), "mid" to held(WALK_ARMS)),
        )
        return GameObject("Walker").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(skeleton)))
            .addComponent(Animator().also { it.useController(asset, skeleton) })
            .addComponent(CharacterAnimationComponent())
    }

    private fun scene(vararg objects: GameObject, running: Boolean = true) = Scene("S").apply {
        objects.forEach(::addChild)
        isRunning = running
        systems.loadScene(this)
    }

    private fun GameObject.hand(): Vector3f {
        val pose = requireComponent<SkeletonComponent>().pose
        val bone = pose.skeleton.getBoneByName("mixamorig:LeftHand").orFail().index
        val parents = IkPass.parentsOf(pose.skeleton)
        return IkSolvers.globalOf(parents, pose.localTransforms, bone).getTranslation(Vector3f())
    }

    private fun handIn(state: String): Vector3f {
        val machine = character().requireComponent<Animator>().stateMachine.orFail()
        machine.parameters.setBool(state, true)
        machine.start()
        return TestHumanoid.positions(TestHumanoid.skeleton(), machine.pose).getValue("LeftHand")
    }

    private fun assertShows(state: String, character: GameObject, what: String) =
        assertEquals(0f, handIn(state).distance(character.hand()), 1e-4f, what)

    @Test
    fun SceneStart_TheFirstFrameShowsTheFirstState_AndNothingMovesAfterIt() {
        val walker = character()
        assertTrue(handIn("walk").distance(walker.hand()) > 0.1f, "the bind pose is not the walk")
        scene(walker)
        repeat(30) {
            systems.update(dt)
            assertShows("walk", walker, "frame $it")
        }
    }

    @Test
    fun Restart_TheFrameBeforeTheSceneRuns_AndTheFramesHeldForLoading_ShowTheStartState() {
        scene(character())
        repeat(5) { systems.update(dt) }

        val walker = character()
        val restarted = scene(walker, running = false)
        systems.update(dt)
        assertShows("idle", walker, "the restarted scene does not run yet")
        restarted.isRunning = true
        systems.paused = true
        repeat(3) { systems.update(dt) }
        assertShows("idle", walker, "held for loading")
        systems.paused = false
        systems.update(dt)
        assertShows("walk", walker, "the first simulated frame")
    }

    @Test
    fun SpawnedLater_EvenAfterTheAnimationRan_IsNeverSeenInTheBindPose() {
        val running = scene()
        repeat(5) { systems.update(dt) }
        val early = character().also(running::addChild)
        systems.update(dt)
        assertShows("walk", early, "spawned between two frames")

        val walker = character()
        late.spawn = walker
        systems.update(dt)
        assertShows("idle", walker, "spawned after the animation of this frame")
        systems.update(dt)
        assertShows("walk", walker, "its first update")
    }

    @Test
    fun LaterStateChanges_StillFade() {
        val walker = character()
        scene(walker)
        systems.update(dt)
        val machine = walker.requireComponent<Animator>().stateMachine.orFail()
        machine.parameters.setBool("walk", false)
        machine.reset()
        machine.parameters.setBool("walk", true)
        machine.update(dt)
        assertTrue(machine.isTransitioning)
    }

    @Test
    fun NoController_TheFirstRequestReplacesTheSavedClipWithoutAFade_TheNextOneFades() {
        val clips = listOf("idle", "walk").map { Animation(it, emptyList(), 1f, "$it.glb") }
        val animator = Animator(clips.toMutableList(), currentAnimation = clips[0], isPlaying = true)
        val walker = GameObject("Walker").addComponent(Transform())
            .addComponent(SkeletonComponent(SkeletonPose(TestHumanoid.skeleton())))
            .addComponent(animator)
            .addComponent(CharacterAnimationComponent())
        scene(walker)
        systems.update(dt)
        assertEquals("walk", animator.currentAnimation?.name)
        assertNull(animator.previousAnimation)
        assertEquals(0f, animator.blendTime)

        animator.play(clips[0], blend = 0.2f)
        assertEquals(0.2f, animator.blendTime)
    }

    private companion object {
        const val IDLE_ARMS = 85f
        const val WALK_ARMS = 45f
    }
}
