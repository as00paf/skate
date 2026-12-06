package com.pafoid.skate.game.samples

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.meta.ModelCollision
import com.pafoid.skate.engine.assets.meta.ModelImportSettings
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.data.models.MeshPart
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.physics3d.ModelColliders
import com.pafoid.skate.engine.physics3d.bullet.BulletPhysics3D
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.engine.render.VAOLoader
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** PHY-44: the showcase's imported bank, loaded from disk like a drop from the Assets panel, gets its mesh collider. */
class FeatureShowcaseImportedModelTest {

    @TempDir
    lateinit var assets: File

    private val vao = mockk<VAOLoader>().also {
        every { it.loadToVAO(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()) } answers {
            MeshPart(vertices = arg(4), indices = arg(3))
        }
    }

    private fun scene(): Scene {
        val manager = mockk<AssetsManager>(relaxed = true).also {
            every { it.loadModel(any()) } returns `3dModel`(skeleton = Skeleton(Bone(0, "root"), 1))
            every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
        }
        val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns manager }
        val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = assets.path + File.separator }
        return FeatureShowcase(prefabs).populate(Scene(FeatureShowcase.SCENE_NAME))
    }

    private fun placedBank(at: Vector3f): GameObject {
        val file = FeatureShowcase.writeImportedModel(assets)!!
        val model = AssimpLoader(mockk(relaxed = true), vao).loadModel(file.path)
        return GameObject("ShowcaseImportedBank").addComponent(Transform(Vector3f(at))).also { ModelColliders.applyTo(it, model) }
    }

    @Test
    fun importedBank_SidecarAsksForAMesh_AndPlacingItAddsAStaticMeshCollider() {
        val file = FeatureShowcase.writeImportedModel(assets)!!
        assertEquals(ModelCollision.MESH, ModelImportSettings.read(file).collision)

        val model = AssimpLoader(mockk(relaxed = true), vao).loadModel(file.path)
        val obj = GameObject("ShowcaseImportedBank")
        val collider = ModelColliders.applyTo(obj, model) as MeshCollider3D

        assertTrue(collider.indices.size >= 3 && collider.indices.size % 3 == 0)
        assertTrue(collider.vertices.all { it.x in -1.01f..1.01f && it.y >= -0.01f })
        assertEquals(BodyType.Static, obj.getComponent<RigidBody3D>()!!.bodyType)
    }

    @Test
    fun physicsArea_HasThePadAndABallAboveIt() {
        val scene = scene()
        val names = scene.children.map { it.name }
        assertTrue(FeatureShowcase.IMPORTED_MODEL_PAD in names)
        val ball = scene.children.first { it.name == FeatureShowcase.IMPORTED_MODEL_BALL }
        assertNotNull(ball.getComponent<RigidBody3D>())
        assertTrue(FeatureShowcase.importedModelFile(assets).let { it.isFile && it.name == "ShowcaseImportedBank.obj" && it.parentFile.name == "Models" })
    }

    @Test
    fun ballOverThePad_LandsOnTheDroppedBank_NotTheFloor() {
        NativeLibraryLoader().loadNativeLibrary()
        val world = BulletPhysics3D(mockk<DebugRenderer>(relaxed = true))
        try {
            val scene = scene()
            val pad = scene.children.first { it.name == FeatureShowcase.IMPORTED_MODEL_PAD }.getComponent<Transform>()!!.translation
            val ball = scene.children.first { it.name == FeatureShowcase.IMPORTED_MODEL_BALL }
            world.add(GameObject("Floor").addComponent(Transform(Vector3f(pad.x, -0.5f, pad.z)))
                .addComponent(RigidBody3D(0f, BodyType.Static)).addComponent(BoxCollider3D(Vector3f(5f, 0.5f, 5f))))
            world.add(placedBank(Vector3f(pad.x, 0f, pad.z)))
            world.add(ball)

            repeat(50) { world.step(1f / 60f) }

            val y = ball.getComponent<RigidBody3D>()!!.rawBody!!.getLocation(Vector3f()).y
            assertTrue(y > 0.45f, "ball at y=$y: it fell through the bank onto the floor")
        } finally {
            world.destroy()
        }
    }
}
