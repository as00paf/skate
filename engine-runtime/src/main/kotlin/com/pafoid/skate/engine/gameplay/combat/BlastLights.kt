package com.pafoid.skate.engine.gameplay.combat

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PointLightComponent
import com.pafoid.skate.engine.ecs.components.Transform
import org.joml.Vector3f

/** Pooled lights that go out by themselves, at most [maxLive] at once. Without shadows, which cost too much. */
internal class BlastLights(private val maxLive: Int) {
    private class Flash {
        val transform = Transform()
        val light = PointLightComponent(constant = 1f, linear = 0f).apply { castsShadows = false }
        val go = GameObject("Explosion:light").addComponent(transform).addComponent(light)
            .also { it.isRuntimeOnly = true }
        var peak = 0f
        var seconds = 0f
        var left = 0f
    }

    private val live = ArrayList<Flash>()
    private val pool = ArrayList<Flash>()

    fun flash(scene: Scene, look: ExplosionLook, at: Vector3f, radius: Float) {
        if (live.size >= maxLive || look.lightSeconds <= 0f) return
        val flash = pool.removeLastOrNull() ?: Flash()
        flash.transform.translation.set(at)
        flash.transform.worldMatrix.setTranslation(at)
        flash.light.color.set(look.lightColor)
        flash.light.quadratic = FALLOFF / (radius * radius)
        flash.peak = look.lightIntensity
        flash.light.intensity = flash.peak
        flash.seconds = look.lightSeconds
        flash.left = look.lightSeconds
        scene.addChild(flash.go)
        live += flash
    }

    fun update(dt: Float) {
        live.removeAll { flash ->
            flash.left -= dt
            val share = (flash.left / flash.seconds).coerceAtLeast(0f)
            flash.light.intensity = flash.peak * share * share
            (share == 0f).also { if (it) recycle(flash) }
        }
    }

    fun dropAll() {
        live.forEach(::recycle)
        live.clear()
    }

    private fun recycle(flash: Flash) {
        flash.go.parent?.removeChild(flash.go)
        pool += flash
    }

    private companion object {
        /** At the blast's radius the light is down to a fifth. */
        const val FALLOFF = 4f
    }
}
