package com.pafoid.skate.engine.ecs.components

import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.serialization.Serializer
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** ANI-35: scene files keep the skeleton's definition and authored settings, never the animated runtime state. */
class AnimationRuntimeStateSerializationTest {

    private val json = Serializer().json

    private fun skeleton(): Skeleton {
        val root = Bone(0, "hips", Matrix4f().translation(0f, 1f, 0f))
        root.inverseBindMatrix.translation(0f, -1f, 0f)
        root.addChild(Bone(1, "spine", Matrix4f().translation(0f, 0.5f, 0f)))
        return Skeleton(root, 2)
    }

    private fun translation(m: Matrix4f) = m.getTranslation(Vector3f())

    @Test
    fun SkeletonSave_DropsAnimatedPoseAndKeepsBindPose() {
        val component = SkeletonComponent(SkeletonPose(skeleton()))
        val hips = component.pose.skeleton.bones[0]!!
        // Animate: the bone's local transform and the pose arrays move away from the bind pose.
        hips.localTransform.translation(7f, 0f, 0f)
        hips.worldTransform.translation(7f, 0f, 0f)
        component.pose.localTransforms[0].translation(5f, 0f, 0f)
        component.pose.globalTransforms[0].translation(5f, 0f, 0f)

        val text = json.encodeToString(SkeletonComponent.serializer(), component)
        listOf("localTransform", "worldTransform", "localTransforms", "globalTransforms", "bones").forEach {
            assertFalse(text.contains("\"$it\""), "runtime field '$it' saved:\n$text")
        }

        val loaded = json.decodeFromString(SkeletonComponent.serializer(), text)
        val loadedHips = loaded.pose.skeleton.bones[0]!!
        assertEquals(Vector3f(0f, 1f, 0f), translation(loadedHips.bindLocalTransform))
        assertEquals(Vector3f(0f, 1f, 0f), translation(loadedHips.localTransform), "a loaded bone starts at its bind pose")
        assertEquals(Vector3f(0f, -1f, 0f), translation(loadedHips.inverseBindMatrix))
        assertEquals(Vector3f(0f, 1f, 0f), translation(loaded.pose.localTransforms[0]), "a loaded pose starts at the bind pose")
        assertEquals(2, loaded.pose.skeleton.getAllBones().size)
        assertEquals("spine", loaded.pose.skeleton.bones[1]!!.name)
        assertTrue(loadedHips.children.single() === loaded.pose.skeleton.bones[1], "the index lookup is rebuilt from the bone tree")
    }

    @Test
    fun RagdollSave_DropsState() {
        val text = json.encodeToString(RagdollComponent.serializer(), RagdollComponent(state = RagdollState.RAGDOLL))
        assertFalse(text.contains("\"state\""), text)
        assertEquals(RagdollState.ANIMATED, json.decodeFromString(RagdollComponent.serializer(), text).state)
    }

    @Test
    fun AnimatorSave_DropsPlaybackClockAndKeepsPlaysOnLoad() {
        val animator = Animator(isPlaying = true, currentTime = 3f, blendTime = 0.1f, blendDuration = 0.5f, previousTime = 2f)
        val text = json.encodeToString(Animator.serializer(), animator)
        listOf("currentTime", "previousTime", "blendTime", "blendDuration").forEach {
            assertFalse(text.contains("\"$it\""), "runtime field '$it' saved:\n$text")
        }
        val loaded = json.decodeFromString(Animator.serializer(), text)
        assertTrue(loaded.isPlaying, "isPlaying is the authored plays-on-load flag")
        assertEquals(0f, loaded.currentTime)
    }
}
