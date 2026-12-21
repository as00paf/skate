package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The editor's frame loop on a real scene: editor systems keep working, gameplay waits for Play. */
class EditModeSmokeTest {

    private class Ticker : Component() {
        var ticks = 0
        override fun update(dt: Float) {
            ticks++
        }
    }

    private val ticker = Ticker()
    private val rigTransform = Transform()
    private val propTransform = Transform(translation = Vector3f(0f, 1f, 0f))
    private val prop = GameObject("Prop").apply { addComponent(propTransform) }
    private val rig = GameObject("Rig").apply {
        addComponent(rigTransform)
        addComponent(ticker)
        addChild(prop)
    }
    private val scene = Scene("Level").apply { addChild(rig) }
    private val systems = SystemManager().apply {
        addSystem(GameObjectManager())
        addSystem(TransformSystem())
        addSystem(AnimationSystem())
        addSystem(IkSetupSystem())
        addSystem(FlickRestoreSystem())
        addSystem(RespawnSystem())
        loadScene(scene)
        start()
    }

    private fun propWorldX() = propTransform.worldMatrix.getTranslation(Vector3f()).x

    private fun frames(n: Int) = repeat(n) { systems.update(1f / 60f); systems.render() }

    @Test
    fun EditMode_TransformsFollowEdits_GameplayWaitsForPlay() {
        frames(2)
        rigTransform.translation.x = 5f
        frames(1)
        assertEquals(5f, propWorldX(), 1e-5f, "moving a rig in the editor moves its prop")
        assertEquals(0, ticker.ticks, "objects do not update outside Play")

        scene.isRunning = true
        frames(3)
        assertEquals(3, ticker.ticks, "Play updates the objects")

        scene.isRunning = false
        rigTransform.translation.x = -2f
        frames(2)
        assertEquals(-2f, propWorldX(), 1e-5f, "transforms still follow edits after Stop")
        assertEquals(3, ticker.ticks, "Stop freezes the objects again")
    }
}
