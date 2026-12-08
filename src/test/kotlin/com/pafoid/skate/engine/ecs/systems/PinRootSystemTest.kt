package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.RootBone
import com.pafoid.skate.engine.animation.edit.SkAnimFormat
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ANI-56: through [AnimationSystem], the skater (root motion off) climbing out plays `climb_up` with its hips held
 * where the body is, instead of rising 2 m off it while gameplay lifts the body.
 */
class PinRootSystemTest {
    private val james = AssimpLoader(mockk(relaxed = true), mockk(relaxed = true)).loadModel("assets/Models/james.glb").skeleton!!

    private fun load(path: String): Animation {
        val file = File(EngineDefaults.REPO_ASSETS_DIR, EngineDefaults.logicalPath(path)!!)
        return SkAnimFormat.toAnimation(SkAnimFormat.decode(file.readText()), file.path)
    }

    @Test
    fun Skater_ClimbOut_HipsStayOnTheBody() {
        val scene = Scene("Climb").apply { isRunning = true }
        val animator = Animator(animations = listOf("idle_0", "walking", "running", "jump", "falling idle", "skate riding")
            .map { Animation(it, emptyList(), 1f, "$it.fbx") }.toMutableList()).apply { controllerPath = EngineDefaults.Animations.SKATER_CONTROLLER }
        val go = GameObject("Skater").addComponent(Transform()).addComponent(SkeletonComponent(SkeletonPose(james))).addComponent(animator).also(scene::addChild)
        val system = AnimationSystem().also { it.init(scene) }
        assertFalse(animator.rootMotion.enabled, "the skater's Animator has no root motion")
        assert(animator.resolveController(LoggerService(), james, loadClip = ::load))
        animator.play("climb_up")
        val root = RootBone.resolve(james)!!
        val rest = root.restModel.getTranslation(Vector3f())
        val pose = go.getComponent<SkeletonComponent>()!!.pose
        repeat(200) {
            system.update(1f / 60f)
            if (it > 20) assertEquals(0f, pose.globalTransforms[root.index].getTranslation(Vector3f()).distance(rest), 0.01f, "frame $it")
        }
        assertEquals("climb_up", animator.stateMachine!!.currentState)
    }
}
