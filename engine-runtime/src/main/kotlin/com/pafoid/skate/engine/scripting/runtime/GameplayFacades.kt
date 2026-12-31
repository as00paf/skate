package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.config.EnvironmentPreset
import com.pafoid.skate.engine.ecs.systems.changeSmoothly
import com.pafoid.skate.engine.ecs.systems.findMountObject
import com.pafoid.skate.engine.gameplay.CharacterPosture
import com.pafoid.skate.engine.gameplay.CharacterStatus
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.camera.ChaseView
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.clouds.CloudLayerComponent
import com.pafoid.skate.engine.render.particles.ParticleSimulator
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.scripting.api.ScriptCharacter
import com.pafoid.skate.engine.scripting.api.ScriptClouds
import com.pafoid.skate.engine.scripting.api.ScriptDestructible
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptFollowCamera
import com.pafoid.skate.engine.scripting.api.ScriptMountRider
import com.pafoid.skate.engine.scripting.api.ScriptParticleEmitter
import com.pafoid.skate.engine.scripting.api.ScriptRagdoll
import com.pafoid.skate.engine.scripting.api.ScriptWorldText
import org.joml.Vector3f
import org.joml.Vector4f

internal class CharacterFacade(private val go: GameObject) : ScriptCharacter {
    private val now: CharacterStatus? get() = CharacterStatus.of(go)
    override val traversal: String get() = (now?.traversal ?: TraversalState.NONE).name
    override val posture: String get() = (now?.posture ?: CharacterPosture.STAND).name
    override val swim: String get() = (now?.swim ?: SwimState.NONE).name
    override val grounded: Boolean get() = now?.grounded == true
}

internal class DestructibleFacade(private val destructible: DestructibleComponent) : ScriptDestructible {
    override val broken: Boolean get() = destructible.broken
}

/** Switches [RagdollComponent.state]; the physics and ragdoll systems carry it out on their next step. */
internal class RagdollFacade(private val ragdoll: RagdollComponent) : ScriptRagdoll {
    override val state: String get() = shown(ragdoll.state).name
    override val limp: Boolean get() = ragdoll.state == RagdollState.RAGDOLL || ragdoll.state == RagdollState.POWERED
    override val bonesBuilt: Boolean get() = ragdoll.bonesBuilt

    override fun goLimp(): Boolean = switch(RagdollState.RAGDOLL)
    override fun power(): Boolean = switch(RagdollState.POWERED)
    override fun recover(): Boolean = switch(RagdollState.ANIMATED)

    private fun switch(to: RagdollState): Boolean {
        if (shown(ragdoll.state) == to) return false
        ragdoll.state = to
        return true
    }

    /** BLENDING is not implemented and runs as ANIMATED. */
    private fun shown(state: RagdollState) = if (state == RagdollState.BLENDING) RagdollState.ANIMATED else state
}

internal class ParticleEmitterFacade(private val emitter: ParticleEmitter) : ScriptParticleEmitter {
    override val isPlaying: Boolean get() = emitter.runtime.playing
    override val particleCount: Int get() = emitter.runtime.pool.count
    override var emissionRate: Float
        get() = emitter.emissionRate
        set(value) { if (value.isFinite() && value >= 0f) emitter.emissionRate = value }
    override var startColor: Vector4f
        get() = Vector4f(emitter.startColor)
        set(value) = setColor(emitter.startColor, value)
    override var endColor: Vector4f
        get() = Vector4f(emitter.endColor)
        set(value) = setColor(emitter.endColor, value)
    override var startSize: Float
        get() = emitter.startSize
        set(value) { if (value.isFinite()) emitter.startSize = value }
    override var endSize: Float
        get() = emitter.endSize
        set(value) { if (value.isFinite()) emitter.endSize = value }
    override var speedMin: Float
        get() = emitter.speedMin
        set(value) { if (value.isFinite()) emitter.speedMin = value }
    override var speedMax: Float
        get() = emitter.speedMax
        set(value) { if (value.isFinite()) emitter.speedMax = value }
    override var endSpeedScale: Float
        get() = emitter.endSpeedScale
        set(value) { if (value.isFinite()) emitter.endSpeedScale = value }
    override var lifetimeMin: Float
        get() = emitter.lifetimeMin
        set(value) { if (value.isFinite()) emitter.lifetimeMin = value }
    override var lifetimeMax: Float
        get() = emitter.lifetimeMax
        set(value) { if (value.isFinite()) emitter.lifetimeMax = value }
    override var gravity: Vector3f
        get() = Vector3f(emitter.gravity)
        set(value) { if (value.isFinite) emitter.gravity.set(value) }
    override var lit: Boolean by emitter::lit
    override var litBrightness: Float
        get() = emitter.litBrightness
        set(value) { if (value.isFinite() && value >= 0f) emitter.litBrightness = value }

    private fun setColor(color: Vector4f, value: Vector4f) {
        if (value.isFinite) color.set(value).max(NO_COLOR).min(FULL_COLOR)
    }

    override fun play() = emitter.play()
    override fun stop() = emitter.stop()
    override fun clear() = emitter.clear()

    override fun burst(count: Int): Boolean {
        if (count < 1) return false
        val cap = emitter.maxParticles.coerceIn(0, ParticleSimulator.MAX_PARTICLES)
        val runtime = emitter.runtime
        runtime.pendingBurst = (runtime.pendingBurst.toLong() + count).coerceAtMost(cap.toLong()).toInt()
        return true
    }

    private companion object {
        val NO_COLOR = Vector4f(0f)
        val FULL_COLOR = Vector4f(1f)
    }
}

internal class CloudsFacade(
    private val clouds: CloudLayerComponent,
    private val warn: (String) -> Unit,
) : ScriptClouds {
    override val coverage: Float get() = clouds.coverage
    override val density: Float get() = clouds.density
    override val transitioning: Boolean get() = clouds.transitioning

    override fun applyPreset(preset: String): Boolean = transitionTo(preset, seconds = 0f)

    override fun transitionTo(preset: String, seconds: Float): Boolean {
        val weather = EnvironmentPreset.entries.firstOrNull { it.name.equals(preset, ignoreCase = true) }
        return when {
            weather == null ->
                refuse("no preset '$preset'; presets are ${EnvironmentPreset.entries.joinToString()}")
            !seconds.isFinite() -> refuse("$seconds seconds is not finite")
            else -> {
                clouds.transitionTo(weather, seconds)
                true
            }
        }
    }

    override fun transitionTo(coverage: Float, density: Float, seconds: Float): Boolean {
        if (!coverage.isFinite() || !density.isFinite() || !seconds.isFinite()) {
            return refuse("coverage $coverage, density $density and $seconds seconds must be finite")
        }
        clouds.transitionTo(coverage, density, seconds)
        return true
    }

    private fun refuse(why: String): Boolean {
        warn("Cannot change the clouds: $why")
        return false
    }
}

internal class WorldTextFacade(private val label: WorldTextComponent) : ScriptWorldText {
    override var key: String by label::key
    override var args: List<String>
        get() = label.args
        set(value) { label.args = value.toList() }
    override var text: String by label::text
    override var color: Vector4f
        get() = Vector4f(label.color)
        set(value) { label.color.set(value) }
}

internal class FollowCameraFacade(
    private val camera: FollowCameraComponent,
    private val go: GameObject,
    private val env: ScriptFacadeEnv,
) : ScriptFollowCamera {
    override var target: ScriptEntity?
        get() = camera.targetName.takeIf { it.isNotBlank() }
            ?.let { name -> sceneRoot(go).getAllChildren().firstOrNull { it !== go && it.name == name } }
            ?.let { ScriptEntityImpl(it, env) }
        set(value) = camera.changeSmoothly { targetName = value?.name.orEmpty() }

    override var distance: Float
        get() = camera.distance
        set(value) = change(value) { distance = it }

    override var fov: Float
        get() = camera.state.run {
            when {
                !scriptFov.isNaN() -> scriptFov
                !authoredFov.isNaN() -> authoredFov
                else -> currentFov
            }
        }
        set(value) {
            if (value.isFinite()) camera.state.scriptFov = value.coerceIn(ChaseView.MIN_FOV, ChaseView.MAX_FOV)
        }

    override val currentFov: Float get() = go.getComponent<CameraComponent>()?.fov ?: Float.NaN

    override var yawOffset: Float
        get() = camera.state.yawOffset
        set(value) { if (value.isFinite()) camera.state.yawOffset = value }

    override var speedFov: Float
        get() = camera.speedFov
        set(value) = change(value) { speedFov = it }

    override var speedFovAt: Float
        get() = camera.speedFovAt
        set(value) = change(value) { speedFovAt = it }

    override var lookAhead: Float
        get() = camera.lookAhead
        set(value) = change(value) { lookAhead = it }

    override var lookAheadMax: Float
        get() = camera.lookAheadMax
        set(value) = change(value) { lookAheadMax = it.coerceAtMost(MAX_LOOK_AHEAD) }

    override var maxTrail: Float
        get() = camera.maxTrail
        set(value) = change(value) { maxTrail = it }

    private fun change(value: Float, set: FollowCameraComponent.(Float) -> Unit) {
        if (value.isFinite() && value >= 0f) camera.changeSmoothly { set(value) }
    }

    override val trauma: Float get() = camera.state.trauma

    override fun shake(amount: Float): Boolean {
        if (!amount.isFinite() || amount <= 0f) return false
        camera.shake(amount)
        return true
    }

    private companion object {
        const val MAX_LOOK_AHEAD = 45f
    }
}

internal class MountRiderFacade(
    private val rider: MountRiderComponent,
    private val go: GameObject,
    private val env: ScriptFacadeEnv,
) : ScriptMountRider {
    override val mounted: Boolean get() = rider.mounted
    override val carried: Boolean get() = rider.carried
    override val mountObject: ScriptEntity? get() = findMount()?.let { ScriptEntityImpl(it, env) }
    override val distance: Float get() = rider.mountDistance

    override fun mount(): Boolean {
        if (!rider.enabled || rider.mounted || findMount() == null) return false
        rider.requested = MountRequest.MOUNT
        return true
    }

    override fun dismount(): Boolean {
        if (!rider.enabled || !rider.mounted) return false
        rider.requested = MountRequest.DISMOUNT
        return true
    }

    /** Mount systems look among the rider's siblings at the top of the scene. */
    private fun findMount(): GameObject? = findMountObject(sceneRoot(go), rider.mountTargetName, go)
}

private fun sceneRoot(go: GameObject): GameObject = generateSequence(go) { it.parent }.last()
