package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScenePhysicsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.CollisionLayerTable
import com.pafoid.skate.engine.physics3d.Physics3DFactory
import com.pafoid.skate.engine.physics3d.native.NativeLibraryLoader
import com.pafoid.skate.engine.render.renderer.DebugRenderer
import com.pafoid.skate.templates.blankAssets
import com.pafoid.skate.templates.showcase.FeatureShowcase
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

class PhysicsSystemShowcaseLayersTest {
    private val assetsManager = blankAssets()
    private val engine = mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assetsManager }

    @AfterEach
    fun reset() {
        Physics3DFactory.collisionLayers = CollisionLayerTable()
    }

    private fun floorAndBall(): Scene {
        val showcase = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" })
        val ball = requireNotNull(showcase.findFirstByName(BALL))
        val at = requireNotNull(ball.getComponent<Transform>()).translation
        val floor = showcase.children.single { it.name.startsWith("Floor") && it.covers(at.x, at.z) }
        floor.name = FLOOR
        requireNotNull(ball.getComponent<RigidBody3D>()).collisionLayer = 0b10
        return Scene("Layers").apply {
            addComponent(ScenePhysicsComponent())
            addChild(floor)
            addChild(ball)
        }
    }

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
            val floor = requireNotNull(scene.children.single { it.name == FLOOR }.getComponent<Transform>())
            val floorTop = floor.translation.y + floor.scale.y
            val ball = requireNotNull(scene.children.single { it.name == BALL }.getComponent<Transform>())
            return ball.translation.y to floorTop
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

    private fun GameObject.covers(x: Float, z: Float): Boolean {
        val t = getComponent<Transform>() ?: return false
        return abs(x - t.translation.x) <= t.scale.x && abs(z - t.translation.z) <= t.scale.z
    }

    private companion object {
        const val BALL = "[Physics] Ball"
        const val FLOOR = "Floor under the ball"
    }
}
