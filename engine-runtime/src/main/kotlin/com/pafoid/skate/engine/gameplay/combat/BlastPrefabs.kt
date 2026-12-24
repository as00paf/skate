package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.utils.WORLD_UP
import org.joml.Quaternionf
import org.joml.Vector3f

/** The prefabs weapons show in place of the built-in explosion. Their emitters play once, then the object goes. */
internal class BlastPrefabs(private val spawn: (String) -> GameObject?) {
    private class Shown(val go: GameObject, var left: Float)

    private val live = ArrayList<Shown>()

    val liveCount: Int get() = live.size

    /** False when [prefab] cannot be loaded. */
    fun show(scene: Scene, prefab: String, at: Vector3f, up: Vector3f): Boolean {
        val go = spawn(prefab) ?: return false
        val transform = go.getComponent<Transform>() ?: Transform().also { go.addComponent(it) }
        transform.translation.set(at)
        transform.setOrientation(Quaternionf().rotationTo(WORLD_UP, up))
        go.isRuntimeOnly = true
        val emitters = emittersOf(go)
        emitters.forEach { it.looping = false }
        scene.addChild(go)
        live += Shown(go, emitters.maxOfOrNull { it.duration + it.lifetimeMax } ?: MIN_SECONDS)
        return true
    }

    /** Loads what [prefab] is drawn with, out of sight, so that its first explosion does not stall the game. */
    fun prepare(scene: Scene, prefab: String) {
        if (show(scene, prefab, Vector3f(0f, OUT_OF_SIGHT, 0f), Vector3f(WORLD_UP))) live.last().left = PREPARE_SECONDS
    }

    fun update(dt: Float) {
        live.removeAll { shown ->
            shown.left -= dt
            (shown.left <= 0f || shown.go.parent == null).also { if (it) remove(shown.go) }
        }
    }

    fun dropAll() {
        live.forEach { remove(it.go) }
        live.clear()
    }

    private fun remove(go: GameObject) {
        go.parent?.removeChild(go)
    }

    private fun emittersOf(go: GameObject): List<ParticleEmitter> =
        listOfNotNull(go.getComponent<ParticleEmitter>()) + go.children.flatMap(::emittersOf)

    private companion object {
        const val MIN_SECONDS = 1f
        const val PREPARE_SECONDS = 0.2f

        /** Metres. */
        const val OUT_OF_SIGHT = -5000f
    }
}
