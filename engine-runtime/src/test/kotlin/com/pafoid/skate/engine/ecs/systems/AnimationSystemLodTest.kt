package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.AnimationLodSettings
import com.pafoid.skate.engine.animation.AnimationVisibility
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AnimationSystemLodTest {
    private class Viewer(val position: Vector3f, var visible: Boolean = true) : AnimationVisibility {
        override fun isVisible(center: Vector3f, radius: Float) = visible
        override fun viewerPosition(out: Vector3f): Vector3f = out.set(position)
    }

    private val viewer = Viewer(Vector3f())
    private val clip = Animation("idle", emptyList(), 10f, "idle.glb")
    private val animator = Animator(mutableListOf(clip), isPlaying = true).apply {
        currentAnimation = clip
        lod = AnimationLodSettings(nearDistance = 5f, farDistance = 20f, midRate = 8f, farRate = 2f, offscreenRate = 1f)
    }
    private val scene = Scene("S").apply { isRunning = true }
    private val systems = SystemManager().apply {
        addSystem(AnimationSystem(viewer))
        val skeleton = SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "Hips", Matrix4f()), 1)))
        scene.addChild(GameObject("Hero").addComponent(Transform()).addComponent(skeleton).addComponent(animator))
        loadScene(scene)
    }

    /** 1/64 s is exact in binary, so the rates divide evenly. */
    private fun updates(frames: Int): Int {
        var count = 0
        repeat(frames) {
            val before = animator.currentTime
            systems.update(1f / 64f)
            if (animator.currentTime != before) count++
        }
        return count
    }

    @Test
    fun Lod_NearUpdatesEveryFrame_MidAndFarAtTheirRates() {
        viewer.position.set(0f, 0f, 2f)
        assertEquals(128, updates(128))
        viewer.position.set(0f, 0f, 10f)
        assertEquals(16, updates(128), "8 Hz over two seconds")
        viewer.position.set(0f, 0f, 50f)
        assertEquals(4, updates(128), "2 Hz over two seconds")
    }

    @Test
    fun Lod_OffscreenUsesItsRate_DisabledUpdatesEveryFrame_TimeIsNeverLost() {
        viewer.position.set(0f, 0f, 2f)
        viewer.visible = false
        assertEquals(1, updates(1), "the first pose is never skipped")
        assertEquals(2, updates(128))
        assertEquals(2f + 1f / 64f, animator.currentTime, 1e-6f, "skipped frames are caught up")
        animator.lod = animator.lod.copy(enabled = false)
        assertEquals(128, updates(128))
    }
}
