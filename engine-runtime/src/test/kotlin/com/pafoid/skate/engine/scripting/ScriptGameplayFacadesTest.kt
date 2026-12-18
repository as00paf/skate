package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.FollowCameraComponent
import com.pafoid.skate.engine.ecs.components.MountRiderComponent
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.RagdollComponent
import com.pafoid.skate.engine.ecs.components.RagdollState
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.MountSystem
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.MountRequest
import com.pafoid.skate.engine.gameplay.skate.input.FakeActions
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.skate.player.standalone
import com.pafoid.skate.engine.gameplay.skate.player.update
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.render.particles.ParticleSimulator
import com.pafoid.skate.engine.scripting.api.ScriptFollowCamera
import com.pafoid.skate.engine.scripting.api.ScriptMountRider
import com.pafoid.skate.engine.scripting.api.ScriptParticleEmitter
import com.pafoid.skate.engine.scripting.api.ScriptRagdoll
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import org.joml.Matrix4f
import org.joml.Vector2f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Scripts crash a ragdoll and stand it up, burst particles, drive the follow camera and mount a rider. */
class ScriptGameplayFacadesTest {

    @Test
    fun KotlinScript_CrashesAndRecovers() =
        GameplayFacadeScenario(KotlinScriptHost(), "Crash.kts", GameplayFacadeScenario.KOTLIN).run()

    @Test
    fun Lua_CrashesAndRecovers() =
        GameplayFacadeScenario(LuaScriptHost(), "Crash.lua", GameplayFacadeScenario.LUA).run()

    private fun entity(parts: GameObject.() -> GameObject = { this }): ScriptEntityImpl =
        ScriptEntityImpl(GameObject("Thing").addComponent(Transform()).parts())

    @Test
    fun Facades_AreFoundByTypeAndName_AndNullWithoutTheirComponent() {
        val e = entity {
            addComponent(RagdollComponent()).addComponent(ParticleEmitter()).addComponent(FollowCameraComponent())
                .addComponent(MountRiderComponent())
        }
        assertNotNull(e.getComponent<ScriptRagdoll>())
        assertTrue(e.component("Ragdoll") is ScriptRagdoll)
        assertTrue(e.component("ParticleEmitter") is ScriptParticleEmitter)
        assertTrue(e.component("FollowCamera") is ScriptFollowCamera)
        assertTrue(e.component("MountRider") is ScriptMountRider)
        val bare = entity()
        assertNull(bare.getComponent<ScriptRagdoll>())
        assertNull(bare.component("ParticleEmitter"))
        assertFalse(bare.hasComponent(ScriptFollowCamera::class))
        assertNull(bare.component("MountRider"))
    }

    @Test
    fun Ragdoll_PowerAndBlendingReadAsTheStatesTheyRunAs() {
        val ragdoll = RagdollComponent()
        val facade = entity { addComponent(ragdoll) }.getComponent<ScriptRagdoll>()!!
        assertFalse(facade.limp)
        assertFalse(facade.bonesBuilt)
        assertFalse(facade.recover(), "already animated")
        assertTrue(facade.power())
        assertEquals(RagdollState.POWERED, ragdoll.state)
        assertTrue(facade.limp)
        assertEquals("POWERED", facade.state)
        assertFalse(facade.power())
        ragdoll.state = RagdollState.BLENDING
        assertEquals("ANIMATED", facade.state, "BLENDING runs as ANIMATED")
        assertFalse(facade.recover())
    }

    @Test
    fun Particles_BurstAddsUpToMaxParticles_AndRefusesNonPositiveCounts() {
        val emitter = ParticleEmitter(playOnStart = false, emissionRate = 0f, maxParticles = 10, seed = 7)
        val facade = entity { addComponent(emitter) }.getComponent<ScriptParticleEmitter>()!!
        assertFalse(facade.burst(0))
        assertFalse(facade.burst(-3))
        assertTrue(facade.burst(6))
        assertTrue(facade.burst(Int.MAX_VALUE))
        assertEquals(10, emitter.runtime.pendingBurst, "capped by max particles")
        ParticleSimulator.step(emitter, emitter.runtime, 0.1f, Matrix4f())
        assertEquals(10, facade.particleCount)
        assertEquals(0, emitter.runtime.pendingBurst)
        assertFalse(facade.isPlaying)
    }

    @Test
    fun Particles_PlayStopClearAndRate() {
        val emitter = ParticleEmitter(playOnStart = false, emissionRate = 5f, burstCount = 4, maxParticles = 32)
        val facade = entity { addComponent(emitter) }.getComponent<ScriptParticleEmitter>()!!
        facade.emissionRate = -1f
        facade.emissionRate = Float.NaN
        assertEquals(5f, facade.emissionRate, "invalid rates are ignored")
        facade.emissionRate = 0f
        facade.play()
        assertTrue(facade.isPlaying)
        ParticleSimulator.step(emitter, emitter.runtime, 0.1f, Matrix4f())
        assertEquals(4, facade.particleCount, "play fires the emitter's own burst")
        facade.stop()
        assertFalse(facade.isPlaying)
        assertEquals(4, facade.particleCount, "live particles finish their lives")
        facade.clear()
        assertEquals(0, facade.particleCount)
    }

    @Test
    fun Particles_AStoppedEmittersBurstIsDropped_WhenPlayEnds() {
        val emitter = ParticleEmitter(playOnStart = false, emissionRate = 0f)
        entity { addComponent(emitter) }.getComponent<ScriptParticleEmitter>()!!.burst(5)
        emitter.runtime.reset()
        assertEquals(0, emitter.runtime.pendingBurst, "leaving Play forgets a burst that never spawned")
    }

    @Test
    fun FollowCamera_TargetsAreLookedUpByName_ShakeRefusesBadAmounts() {
        val scene = Scene("s")
        val camera = FollowCameraComponent(targetName = "Ghost", distance = 4f)
        val cameraObject = GameObject("Camera").addComponent(Transform()).addComponent(camera)
        val sled = GameObject("Sled").addComponent(Transform())
        scene.addChild(cameraObject)
        scene.addChild(sled)
        val facade = ScriptEntityImpl(cameraObject).getComponent<ScriptFollowCamera>()!!
        assertNull(facade.target, "nothing is called Ghost")
        facade.target = ScriptEntityImpl(sled)
        assertEquals("Sled", facade.target?.name)
        facade.target = null
        assertEquals("", camera.targetName)
        assertNull(facade.target)

        facade.distance = -2f
        facade.distance = Float.POSITIVE_INFINITY
        assertEquals(4f, facade.distance)
        facade.distance = 7f
        assertEquals(7f, camera.distance)

        assertFalse(facade.shake(0f))
        assertFalse(facade.shake(-1f))
        assertFalse(facade.shake(Float.NaN))
        assertEquals(0f, facade.trauma)
        assertTrue(facade.shake(0.7f))
        assertTrue(facade.shake(0.7f))
        assertEquals(1f, facade.trauma, "trauma is capped at 1")
    }

    private class Rig(skater: Boolean) {
        val scene = Scene("s").apply { isRunning = true }
        val rider = MountRiderComponent(mountTargetName = "Sled")
        val hero: GameObject = GameObject("Hero").addComponent(Transform())
            .addComponent(RigidBody3D(80f).apply { rawBody = FakeBodyHandle() }).addComponent(rider)
        val system = MountSystem()

        init {
            if (skater) hero.addComponent(SkateStateComponent())
            scene.addChild(hero)
            val sledBody = RigidBody3D(5f).apply { rawBody = FakeBodyHandle(mass = 5f) }
            scene.addChild(GameObject("Sled").addComponent(Transform()).addComponent(sledBody))
            system.init(scene)
        }

        val facade get() = ScriptEntityImpl(hero).getComponent<ScriptMountRider>()!!
    }

    @Test
    fun MountRider_RefusesWithoutAMountOrWhenThereIsNothingToDo() {
        val r = Rig(skater = false)
        assertFalse(r.facade.dismount(), "not riding")
        assertEquals("Sled", r.facade.mountObject?.name)
        r.rider.mountTargetName = "Nothing"
        assertFalse(r.facade.mount(), "no mount in the scene")
        assertNull(r.facade.mountObject)
        assertEquals(MountRequest.NONE, r.rider.requested)
        r.rider.mountTargetName = "Sled"
        r.rider.mounted = true
        assertFalse(r.facade.mount(), "already riding")
    }

    @Test
    fun MountRider_TheMountSystemLeavesASkatersRequestToItsController() {
        val r = Rig(skater = true)
        assertTrue(r.facade.mount())
        r.system.update(1f / 60f)
        assertFalse(r.rider.mounted)
        assertEquals(MountRequest.MOUNT, r.rider.requested, "the skate controller takes it")
    }

    @Test
    fun MountRider_ASkaterTakesTheRequestAsAMountPress_OutOfRange() {
        val skater = SkateCharacter.standalone()
        val input = CharacterInput(
            move = Vector2f(), actions = FakeActions.skate(), grounded = true, horizontalSpeed = 0f,
            velocityYaw = Float.NaN, yaw = 0f, verticalSpeed = 0f,
        )
        skater.rider.requested = MountRequest.MOUNT
        val motion = skater.update(input, 1f / 60f)
        assertTrue(skater.mounted)
        assertEquals(MountRequest.MOUNT, motion.mount, "the mount system snaps the rider on")
        assertEquals(MountRequest.NONE, skater.rider.requested)
        skater.rider.requested = MountRequest.DISMOUNT
        skater.update(input, 1f / 60f)
        assertFalse(skater.mounted)
    }

    @Test
    fun MountRider_ResetForgetsARequest() {
        val rider = MountRiderComponent().apply { requested = MountRequest.MOUNT }
        rider.reset()
        assertEquals(MountRequest.NONE, rider.requested)
    }
}
