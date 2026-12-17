package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.animation.procedural.TestHumanoid
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.components.MAX_BONES
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.render.EngineStats
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.RhiContext
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class SkinningUboTest {
    private val device = FakeRhiDevice()
    private val shader = mockk<Shader> { every { bindUniformBlock(SkinningUbo.BLOCK_NAME, SkinningUbo.BINDING) } returns true }

    @BeforeEach fun setUp() {
        SkinningUbo.destroy()
        RhiContext.device = device
    }

    @AfterEach fun tearDown() {
        SkinningUbo.destroy()
        RhiContext.device = null
    }

    private fun skeleton() = SkeletonComponent(SkeletonPose(TestHumanoid.skeleton()))

    private fun uploads() = device.events.count { it.startsWith("update ") }

    /** Main pass, then [shadowFaces] shadow faces, then picking, each drawing every skeleton in turn. */
    private fun frame(skeletons: List<SkeletonComponent>, shadowFaces: Int) {
        SkinningUbo.beginFrame()
        repeat(shadowFaces + 2) { skeletons.forEach { SkinningUbo.bind(shader, it) } }
    }

    @Test
    fun ManySkeletonsAcrossManyShadowFaces_UploadEachPaletteOncePerFrame() {
        val skeletons = List(3) { skeleton() }
        val skippedBefore = EngineStats.skinUploadsSkipped.get()
        val uploadsBefore = EngineStats.skinUploads.get()

        frame(skeletons, shadowFaces = 6)
        assertEquals(3, uploads(), "one upload per skeleton, not one per skeleton per shadow face")
        assertEquals(3, EngineStats.skinUploads.get() - uploadsBefore)
        assertEquals(3 * 8 - 3, EngineStats.skinUploadsSkipped.get() - skippedBefore)
        assertEquals(3, SkinningUbo.residentCount)

        // Next frame: two poses changed, one did not
        skeletons[0].markPaletteDirty()
        skeletons[2].markPaletteDirty()
        device.events.clear()
        frame(skeletons, shadowFaces = 6)
        assertEquals(2, uploads())
    }

    @Test
    fun EqualSkeletons_KeepSeparateBuffers() {
        val pose = SkeletonPose(TestHumanoid.skeleton())
        val a = SkeletonComponent(pose)
        val b = SkeletonComponent(pose)
        assertEquals(a, b, "data class equality")
        frame(listOf(a, b), shadowFaces = 4)
        assertEquals(2, SkinningUbo.residentCount)
        assertEquals(2, uploads())
    }

    @Test
    fun ShaderWithoutSkinBlock_BindsNothing() {
        val plain = mockk<Shader> { every { bindUniformBlock(any(), any()) } returns false }
        assertFalse(SkinningUbo.bind(plain, skeleton()))
        assertEquals(0, SkinningUbo.residentCount)
        assertEquals(0, uploads())
    }

    @Test
    fun UnusedSkeleton_IsEvictedAndItsBufferClosed_AfterTheGracePeriod() {
        val kept = skeleton()
        val dropped = skeleton()
        frame(listOf(kept, dropped), shadowFaces = 1)
        repeat(SkinningUbo.EVICT_AFTER_FRAMES) { frame(listOf(kept), shadowFaces = 1) }
        assertEquals(2, SkinningUbo.residentCount, "still within the grace period")

        frame(listOf(kept), shadowFaces = 1)
        assertEquals(1, SkinningUbo.residentCount)
        assertEquals(1, device.events.count { it.startsWith("close ") })

        // Coming back re-creates and re-uploads it
        device.events.clear()
        assertTrue(SkinningUbo.bind(shader, dropped))
        assertEquals(1, uploads())
    }

    @Test
    fun aSkeletonOverTheDevicesJointLimit_IsReported_OnlyWhereTheShaderIsSmaller() {
        assertTrue(SkinningUbo.warnIfOverLimit(boneCount = 65, limit = 56, backend = "OpenGL ES 3.0"))
        assertFalse(SkinningUbo.warnIfOverLimit(boneCount = 56, limit = 56, backend = "OpenGL ES 3.0"))
        assertFalse(SkinningUbo.warnIfOverLimit(boneCount = 65, limit = MAX_BONES, backend = "OpenGL"))
    }
}
