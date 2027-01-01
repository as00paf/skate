package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.BoneAttachment
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BoneAttachmentSystemTest {
    private val skeleton = SkeletonComponent(SkeletonPose(TestHumanoid.skeleton()))
    private val warnings = ArrayList<String>()

    private fun attached(socket: String, playing: Boolean): Pair<GameObject, BoneAttachmentSystem> {
        val empty = GameObject("Hook").addComponent(Transform()).addComponent(BoneAttachment(socket))
        val hero = GameObject("Hero").addComponent(Transform()).addComponent(skeleton)
        hero.addChild(empty)
        val scene = Scene("s").apply { isRunning = playing; addChild(hero) }
        return empty to BoneAttachmentSystem(warnings::add).also { it.init(scene) }
    }

    @Test
    fun AnEmptyEntity_FollowsItsBone() {
        val (empty, system) = attached("leftHand", playing = true)
        val hand = skeleton.pose.skeleton.getBoneByName("mixamorig:LeftHand").orFail().index
        val bone = skeleton.pose.globalTransforms[hand]
        listOf(0f, 0.3f).forEach { up ->
            bone.translateLocal(0f, up, 0f)
            system.update(0f)
            val at = empty.requireComponent<Transform>().translation
            assertTrue(bone.getTranslation(Vector3f()).distance(at) < 1e-4f, "at $at")
        }
        assertTrue(warnings.isEmpty(), "$warnings")
    }

    @Test
    fun AnUnknownSocket_IsReportedOnceWithTheSocketsOfTheSkeleton() {
        val (_, system) = attached("HEAD", playing = true)
        repeat(3) { system.update(0f) }
        val warning = warnings.single()
        assertTrue("'HEAD'" in warning && "'Hook'" in warning && "'Hero'" in warning, warning)
        assertTrue("head" in warning && "rightHand" in warning, warning)
    }

    @Test
    fun ANameStillBeingTypedInTheEditor_IsNotReported() {
        val (_, system) = attached("he", playing = false)
        system.update(0f)
        assertEquals(emptyList<String>(), warnings)
    }
}
