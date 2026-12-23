package com.pafoid.skate.engine.ecs

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

class SceneManagerBindPoseTest {
    private val skeleton = Skeleton(Bone(0, "root").also { it.children.add(Bone(1, "spine")) }, 2)
    private val boneless = Skeleton(Bone(0, "root"), 0)
    private val assets = mockk<AssetsManager>(relaxed = true).also { assets ->
        every { assets.loadModel(any()) } answers {
            val path = firstArg<String>()
            `3dModel`(path, skeleton = if (path == "boneless.glb") boneless else skeleton)
        }
    }
    private val manager = SceneManager(assets, EventSystem(), Serializer(), mockk(relaxed = true), mockk(relaxed = true))

    private fun skinned(name: String, modelPath: String = "skater.glb", animated: Boolean = true) =
        GameObject(name).apply {
            addComponent(RenderComponent(model = `3dModel`(modelPath)))
            if (animated) addComponent(Animator())
        }

    private fun open(vararg objects: GameObject): Scene =
        Scene("S").also { scene -> objects.forEach(scene::addChild); manager.openScene(scene) }

    @Test
    fun OpenScene_AnimatedSkinnedObjectWithoutSkeleton_GetsBindPoseSkeleton() {
        val skater = skinned("Skater")
        val nested = skinned("Nested")
        skater.addChild(nested)

        open(skater)

        listOf(skater, nested).forEach { go ->
            val component = requireNotNull(go.getComponent<SkeletonComponent>()) { go.name }
            assertSame(skeleton, component.pose.skeleton, go.name)
            assertSame(go, component.gameObject, go.name)
            assertEquals(SkeletonPose(skeleton).localTransforms.toList(), component.pose.localTransforms.toList(), go.name)
        }
    }

    @Test
    fun OpenScene_ExistingSkeletonComponent_IsKeptUntouched() {
        val existing = SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "own"), 1)))
        val skater = skinned("Skater").apply { addComponent(existing) }

        open(skater)

        assertSame(existing, skater.getComponent<SkeletonComponent>())
        assertEquals(1, skater.components.count { it is SkeletonComponent })
    }

    @Test
    fun OpenScene_RagdollWithoutAnimator_GetsBindPoseSkeleton() {
        val body = skinned("Body", animated = false).apply { addComponent(RagdollComponent()) }

        open(body)

        assertSame(skeleton, body.requireComponent<SkeletonComponent>().pose.skeleton)
    }

    @Test
    fun SavedObject_HoldsNoSkeleton_AndGetsItBackWhenOpened() {
        val serializer = Serializer()
        val skater = skinned("Skater")
        open(skater)
        skater.requireComponent<SkeletonComponent>()

        val text = serializer.encode(skater)

        assertFalse(text.contains("SkeletonComponent") || text.contains("inverseBindMatrix"), text)
        val loaded = serializer.decode<GameObject>(text)
        assertNull(loaded.getComponent<SkeletonComponent>())
        open(loaded)
        assertSame(skeleton, loaded.requireComponent<SkeletonComponent>().pose.skeleton)
    }

    @Test
    fun OpenScene_NoAnimatorOrNoBones_GetsNoSkeleton() {
        val prop = skinned("Prop", animated = false)
        val rigid = skinned("Rigid", modelPath = "boneless.glb")

        open(prop, rigid)

        assertNull(prop.getComponent<SkeletonComponent>())
        assertNull(rigid.getComponent<SkeletonComponent>())
    }
}
