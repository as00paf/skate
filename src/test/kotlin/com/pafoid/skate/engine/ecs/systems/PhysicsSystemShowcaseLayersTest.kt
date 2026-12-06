package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.game.samples.FeatureShowcase
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * PHY-30 manual test (docs/testing/PHY-30.md) on the Feature Showcase's own Floor and `[Physics] Ball`: the ball on a
 * named layer lands while the matrix lets it collide with Default, and falls through once the pair is unticked.
 */
class PhysicsSystemShowcaseLayersTest {
    private val assetsManager = mockk<AssetsManager>(relaxed = true).also {
        every { it.loadModel(any()) } returns `3dModel`(mesh = listOf(), skeleton = Skeleton(Bone(0, "root"), 1))
        every { it.loadAnimationSync(any()) } returns Animation("walking", emptyList(), 1f, "walking.fbx")
        every { it.getTexture(any()) } returns Texture()
    }
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }

    @AfterEach
    fun reset() {
        Physics3DFactory.collisionLayers = CollisionLayerTable()
    }

    /** The showcase's Floor and Ball alone, in a scene of their own, with the ball on layer 1 ("Ghost"). */
    private fun floorAndBall(): Scene {
        val showcase = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" })
        val floor = showcase.children.single { it.name == "Floor" }
        val ball = showcase.children.single { it.name == BALL }
        ball.getComponent<RigidBody3D>()!!.collisionLayer = 0b10
        return Scene("Layers").apply {
            addComponent(ScenePhysicsComponent())
            addChild(floor)
            addChild(ball)
        }
    }

    /** Ball height after three seconds of Play, and the floor's top. */
    private fun play(table: CollisionLayerTable): Pair<Float, Float> {
        NativeLibraryLoader().loadNativeLibrary()
        Physics3DFactory.collisionLayers = table
        val physics = PhysicsSystem(mockk<DebugRenderer>(relaxed = true))
        val systems = SystemManager().apply { addSystem(physics); addSystem(PhysicsFrameSystem(physics)); start() }
        val scene = floorAndBall()
        systems.loadScene(scene)
        scene.isRunning = true
        try {
            repeat(180) { systems.update(1f / 60f) }
            val floor = scene.children.single { it.name == "Floor" }.getComponent<Transform>()!!
            val floorTop = floor.translation.y + floor.scale.y
            return scene.children.single { it.name == BALL }.getComponent<Transform>()!!.translation.y to floorTop
        } finally {
            systems.destroy()
        }
    }

    @Test
    fun ghostBall_PairTicked_LandsOnTheFloor() {
        val (y, floorTop) = play(CollisionLayerTable().withName(1, "Ghost"))
        assertTrue(y > floorTop, "ball fell through the floor with the pair ticked: y=$y, floor top=$floorTop")
    }

    @Test
    fun ghostBall_PairUnticked_FallsThroughTheFloor() {
        val (y, floorTop) = play(CollisionLayerTable().withName(1, "Ghost").withPair(0, 1, false))
        assertTrue(y < floorTop - 2f, "ball did not fall through: y=$y, floor top=$floorTop")
    }

    private companion object {
        const val BALL = "[Physics] Ball"
    }
}
