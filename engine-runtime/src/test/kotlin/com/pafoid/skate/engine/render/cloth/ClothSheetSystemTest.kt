package com.pafoid.skate.engine.render.cloth

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Shader
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ClothComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ClothSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.environment.WindField
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.cloth.PlaneClothDriver
import com.pafoid.skate.engine.render.RuntimeMeshPool
import com.pafoid.skate.engine.render.lighting.ModelBounds
import com.pafoid.skate.engine.render.renderer.PartOverrides
import com.pafoid.skate.engine.render.renderer.RenderTraversal
import com.pafoid.skate.engine.render.renderer.ShadowRenderer
import com.pafoid.skate.engine.render.renderer.SkinSource
import com.pafoid.skate.engine.render.rhi.FakeRhiDevice
import com.pafoid.skate.engine.render.shadow.CascadeFit
import io.mockk.mockk
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private const val DT = 1f / 60f

class ClothSheetSystemTest {
    private val device = FakeRhiDevice()
    private val pool = RuntimeMeshPool({ device })
    private val environment = EnvironmentComponent(windSpeed = WindField.STRONG)
    private val scene = Scene("cloth").apply { addComponent(environment) }
    private val transforms = TransformSystem().also { it.init(scene) }
    private val cloths = ClothSystem().also { it.init(scene) }
    private val sheets = ClothSheetSystem(pool).also { it.init(scene) }

    private val cloth = ClothComponent()
    private val place = Transform(Vector3f(3f, 2f, 0f))
    private val flag = GameObject("Empty").addComponent(place).addComponent(cloth).also(scene::addChild)

    private fun frame(count: Int = 1) = repeat(count) {
        environment.runtime.step(DT, running = scene.isRunning, animateInEditor = false)
        transforms.update(DT)
        cloths.update(DT)
        sheets.render(1f)
    }

    private fun sheet() = checkNotNull(cloth.sheet) { "the cloth draws nothing" }

    private fun part() = checkNotNull(sheet().model).mesh.single()

    private fun meshesOf(go: GameObject) = buildList { RenderTraversal.forEachMesh(go) { add(it) } }

    @Test
    fun ClothSheet_AClothOnAnEmptyObjectDrawsAndMovesInPlay() {
        frame()
        assertEquals(listOf(sheet()), meshesOf(flag))
        assertTrue(sheet().castShadow)
        val rest = part().vertices.copyOf()
        val bounds = ModelBounds.of(checkNotNull(sheet().model))

        scene.isRunning = true
        frame(60)
        assertTrue(cloth.simulating)
        val moved = part().vertices.indices.maxOf { kotlin.math.abs(part().vertices[it] - rest[it]) }
        assertTrue(moved > 0.1f, "the mesh moved $moved m")
        assertNotEquals(bounds.center, ModelBounds.of(checkNotNull(sheet().model)).center, "culled where it is now")
    }

    @Test
    fun ClothSheet_AtRest_UploadsNothingUntilItMoves() {
        frame()
        device.events.clear()
        val revision = part().revision
        frame(3)
        assertEquals(revision, part().revision)
        assertEquals(emptyList<String>(), device.events)
        place.translation.x += 1f
        frame()
        assertEquals(revision + 1, part().revision)
    }

    @Test
    fun ClothSheet_MovingInPlace_RedrawsTheCachedShadow() {
        scene.isRunning = true
        frame()
        val shadows = ShadowRenderer(mockk<Shader>(relaxed = true))
        val fit = CascadeFit().apply {
            matrix.set(Matrix4f().ortho(-20f, 20f, -20f, 20f, -50f, 50f))
            radius = 20f
            depthRange = 100f
        }
        fun signature(): Long {
            assertEquals(1, shadows.collect(scene).size)
            return shadows.cascadeSignature(fit)
        }
        val before = signature()
        assertEquals(before, signature())
        frame()
        assertNotEquals(before, signature())
    }

    @Test
    fun ClothSheet_TakesItsLookFromTheObjectsRenderComponent() {
        val red = Material(doubleSided = true)
        val own = RenderComponent(material = red, textureScale = 2f, castShadow = false)
        frame()
        assertNotSame(red, PartOverrides.materialOf(sheet(), part()))
        flag.addComponent(own)
        frame()
        assertSame(red, PartOverrides.materialOf(sheet(), part()))
        assertEquals(2f, sheet().textureScale)
        assertFalse(sheet().castShadow)
        assertTrue(part().backFaces)
        own.enabled = false
        frame()
        assertEquals(emptyList<RenderComponent>(), meshesOf(flag))
    }

    @Test
    fun ClothSheet_AGarmentKeepsItsOwnMeshOnly() {
        val garment = RenderComponent()
        flag.addComponent(garment)
        cloth.driver = PlaneClothDriver(1f, 1f, cloth.profile, Matrix4f())
        frame()
        assertNull(cloth.sheet)
        assertEquals(listOf(garment), meshesOf(flag))
        assertEquals(0, pool.liveCount)
    }

    @Test
    fun ClothSheet_OnASkinnedObject_IsNotSkinned() {
        val skeleton = SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "Hips", Matrix4f()), 1)))
        flag.addComponent(skeleton)
        frame()
        assertNull(SkinSource.skeletonOf(flag, sheet().model))
        assertSame(place, SkinSource.transformOf(flag, sheet().model, place))
        assertSame(skeleton, SkinSource.skeletonOf(flag, null))
    }

    @Test
    fun ClothSheet_FollowsEditsOfTheGrid_AndFreesItsMesh() {
        frame()
        val coarse = part().vertices.size
        cloth.profile.rows = 9
        frame()
        assertTrue(part().vertices.size > coarse)
        assertEquals(1, pool.liveCount)

        cloth.profile.columns = 1
        frame()
        assertNull(cloth.sheet, "a single line of particles has no surface")

        cloth.profile.columns = 4
        frame()
        pool.clear()
        frame()
        assertEquals(1, pool.liveCount, "uploaded again after the renderer was torn down")

        cloth.enabled = false
        frame()
        assertNull(cloth.sheet)
        cloth.enabled = true
        frame()
        sheets.destroy()
        assertNull(flag.getComponent<ClothComponent>()?.sheet)
        assertEquals(0, pool.liveCount)
    }
}
