package com.pafoid.skate.engine.render.renderer

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.VAOLoader
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.rhi.PixelFormat
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.engine.render.rhi.TextureDesc
import com.pafoid.skate.engine.render.rhi.TextureType
import com.pafoid.skate.engine.render.shader.ShaderUploads
import com.pafoid.skate.engine.render.shadow.CascadeFit
import com.pafoid.skate.engine.utils.ShaderConst.Uniforms
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * A skinned child mesh uses its nearest ancestor's skeleton and world matrix; named parts can be hidden and named
 * materials overridden, in the colour, picking and shadow paths alike.
 */
class SkinnedChildMeshTest {
    private val device = FakeRhiDevice()
    private val loader = VAOLoader { device }

    @BeforeEach fun setUp() { RhiContext.device = device }
    @AfterEach fun tearDown() { RhiContext.device = null }

    private fun part(name: String, material: Material = Material(), skinned: Boolean = false): MeshPart {
        val uploaded = loader.loadToVAO(positions = FloatArray(9) { it * 0.1f }, textureCoords = FloatArray(6), normals = FloatArray(9), indices = intArrayOf(0, 1, 2))
        return MeshPart(
            vertexCount = 3, vertices = FloatArray(9) { it * 0.1f }, indices = intArrayOf(0, 1, 2), material = material,
            joints = if (skinned) IntArray(12) else IntArray(0), weights = if (skinned) FloatArray(12) { if (it % 4 == 0) 1f else 0f } else FloatArray(0),
            input = uploaded.input, name = name,
        )
    }

    private val transforms = TransformSystem()
    private val scene = Scene()
    private val skeleton = SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "Hips", Matrix4f()), 1)))
    private val skaterTransform = Transform(Vector3f(3f, 0f, 1f))
    private val skater = GameObject("Skater").addComponent(skaterTransform).addComponent(skeleton)
        .addComponent(RenderComponent(`3dModel`(mesh = listOf(part("torso", skinned = true), part("legs", skinned = true)))))
    private val jacketTransform = Transform(Vector3f(0f, 0.5f, 0f))
    private val jacket = GameObject("Equip:TORSO").addComponent(jacketTransform)
        .addComponent(RenderComponent(`3dModel`(mesh = listOf(part("jacket", skinned = true)))))
    private val hatTransform = Transform(Vector3f(0f, 1.8f, 0f))
    private val hat = GameObject("Equip:HEAD").addComponent(hatTransform)
        .addComponent(RenderComponent(`3dModel`(mesh = listOf(part("cap")))))

    init {
        scene.addChild(skater)
        skater.addChild(jacket)
        skater.addChild(hat)
        for (go in listOf(skater, jacket, hat)) transforms.updateTransform(go.getComponent<Transform>()!!)
    }

    @Test
    fun SkinnedChild_UsesTheAncestorsSkeletonAndWorldMatrix_RigidChildKeepsItsOwn() {
        val jacketModel = jacket.getComponent<RenderComponent>()!!.model
        assertSame(skeleton, SkinSource.skeletonOf(jacket, jacketModel))
        assertSame(skaterTransform, SkinSource.transformOf(jacket, jacketModel, jacketTransform))

        val hatModel = hat.getComponent<RenderComponent>()!!.model
        assertNull(SkinSource.skeletonOf(hat, hatModel), "no joints: a rigid accessory is not skinned")
        assertSame(hatTransform, SkinSource.transformOf(hat, hatModel, hatTransform))
        val imported = `3dModel`(mesh = listOf(MeshPart(joints = IntArray(12), weights = FloatArray(12))))
        assertNull(SkinSource.skeletonOf(hat, imported), "an imported mesh without bones has zero weights")

        assertSame(skeleton, SkinSource.skeletonOf(skater, skater.getComponent<RenderComponent>()!!.model), "its own skeleton")

        // Deeper: an intermediate object (a mesh-less group) between the skater and the jacket
        val group = GameObject("Clothes").addComponent(Transform())
        skater.addChild(group)
        val deep = GameObject("Deep").addComponent(Transform()).addComponent(RenderComponent(`3dModel`(mesh = listOf(part("scarf", skinned = true)))))
        group.addChild(deep)
        assertSame(skeleton, SkinSource.skeletonOf(deep, deep.getComponent<RenderComponent>()!!.model))

        // Not under a skeleton at all: nothing to skin with
        val loose = GameObject("Loose").addComponent(Transform()).addComponent(RenderComponent(`3dModel`(mesh = listOf(part("x", skinned = true)))))
        scene.addChild(loose)
        assertNull(SkinSource.skeletonOf(loose, loose.getComponent<RenderComponent>()!!.model))
    }

    @Test
    fun ModelRenderer_SkipsHiddenParts_AndBindsOverridesByMaterialName() {
        val renderer = ModelRenderer(mockk(relaxed = true), { device })
        val skin = Material(name = "skin")
        val cloth = Material(name = "cloth")
        val rc = RenderComponent(`3dModel`(mesh = listOf(part("torso", skin), part("arms", skin), part("pants", cloth))))
        val shader = mockk<Shader>(relaxed = true)

        fun draws(): Int { device.events.clear(); renderer.render(skaterTransform, rc, shader); return device.events.count { it.startsWith("drawIndexed") } }
        assertEquals(3, draws())

        rc.hiddenParts += "torso"
        assertEquals(2, draws(), "a hoodie hides the torso")
        device.events.clear()
        renderer.render(skaterTransform, rc, shader, simple = true)
        assertEquals(2, device.events.count { it.startsWith("drawIndexed") }, "picking skips it too")

        // A composited skin replaces the "skin" material only
        val tattooed = Texture().apply { rhi = device.createTexture(TextureDesc(TextureType.TEXTURE_2D, PixelFormat.RGBA8, 8, 8)) }
        val handle = (tattooed.rhi as FakeRhiDevice.Texture).nativeHandle
        rc.materialOverrides["skin"] = skin.copy(baseColorTexture = tattooed)
        device.events.clear()
        renderer.render(skaterTransform, rc, shader)
        assertEquals(1, device.events.count { it == "texture 0 $handle" }, "only the visible skin part (arms) binds it")
        assertSame(rc.materialOverrides["skin"], PartOverrides.materialOf(rc, rc.model!!.mesh[1]))
        assertSame(cloth, PartOverrides.materialOf(rc, rc.model!!.mesh[2]))

        // Showing the part again restores it
        rc.hiddenParts.clear()
        assertEquals(3, draws())
    }

    @Test
    fun ModelRenderer_DrawsASkinnedChildWithTheSkaterPalette() {
        val renderer = ModelRenderer(mockk(relaxed = true), { device })
        val (shader, uploads) = ShaderUploads.recordingShader()
        val rc = jacket.getComponent<RenderComponent>()!!
        renderer.render(
            SkinSource.transformOf(jacket, rc.model, jacketTransform), rc, shader,
            skeletonComponent = SkinSource.skeletonOf(jacket, rc.model),
        )
        verify { shader.uploadBoolean(Uniforms.HAS_SKIN, true) }
        assertTrue(skaterTransform.worldMatrix in uploads.mat4(Uniforms.TRANSFORMATION_MATRIX))
    }

    @Test
    fun Shadows_SkinTheJacketWithTheSkater_AndDropHiddenParts() {
        val shadowShader = mockk<Shader>(relaxed = true)
        every { shadowShader.bindUniformBlock(any(), any()) } returns true
        val uploads = ShaderUploads.record(shadowShader)
        val renderer = ShadowRenderer(shadowShader)
        val casters = renderer.collect(scene)
        val jacketCaster = casters.single { it.renderComponent === jacket.getComponent<RenderComponent>() }
        assertSame(skeleton, jacketCaster.skeleton)
        assertSame(skaterTransform, jacketCaster.drawTransform)
        val hatCaster = casters.single { it.renderComponent === hat.getComponent<RenderComponent>() }
        assertNull(hatCaster.skeleton)
        assertSame(hatTransform, hatCaster.drawTransform)

        val fit = CascadeFit().apply { matrix.set(Matrix4f().ortho(-20f, 20f, -20f, 20f, -50f, 50f)); radius = 20f; depthRange = 100f }
        fun drawn(): Int { device.events.clear(); renderer.drawCascade(fit); return device.events.count { it.startsWith("drawIndexed") } }
        val all = drawn()
        assertEquals(4, all, "torso, legs, jacket, cap")
        val before = renderer.cascadeSignature(fit)

        skater.getComponent<RenderComponent>()!!.hiddenParts += "torso"
        renderer.collect(scene) // as ShadowPass does each frame: a caster's signature is hashed at collect
        assertEquals(all - 1, drawn())
        assertNotEquals(before, renderer.cascadeSignature(fit), "hiding a part re-renders the cached shadow layer")
        assertTrue(skaterTransform.worldMatrix in uploads.mat4(Uniforms.MODEL_MATRIX))
        assertTrue(device.uniformBindings.isNotEmpty(), "the skater's palette is bound")
    }
}
