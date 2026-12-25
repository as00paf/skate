package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.getComponent
import io.mockk.mockk
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ApplyAnimationCommandTest {
    @Test
    fun RiggedModelJustPlaced_GetsItsSkeletonAndAnimator() {
        val rig = Skeleton(Bone(0, "Hips", Matrix4f()), 1)
        val james = GameObject("james").addComponent(RenderComponent(`3dModel`("james.glb", skeleton = rig)))
        val command = ApplyAnimationCommand(james, Animation("Idle", path = "idle.fbx"), mockk(relaxed = true))

        repeat(2) {
            command.execute()
            assertTrue(command.wasSuccessful())
            assertEquals(rig, james.getComponent<SkeletonComponent>()?.pose?.skeleton)
            assertNotNull(james.getComponent<Animator>())
            command.undo()
            assertNull(james.getComponent<SkeletonComponent>())
            assertNull(james.getComponent<Animator>())
        }
    }
}
