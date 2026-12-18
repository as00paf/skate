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
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.MountSystem
import com.pafoid.skate.engine.physics3d.FakeBodyHandle
import com.pafoid.skate.engine.render.particles.ParticleSimulator
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * The script facades in one game, for every host: a Director script crashes the Hero (ragdoll limp, snow puff burst,
 * camera retargeted to the Sled and shaken, Hero mounted on the Sled), then stands it back up and dismounts it. The
 * [MountSystem] and the particle simulator run between frames as the engine would.
 */
class GameplayFacadeScenario(private val host: ScriptHost, private val path: String, private val source: String) {
    val scene = Scene("crash").apply { isRunning = true }
    val ragdoll = RagdollComponent()
    val puff = ParticleEmitter(playOnStart = false, emissionRate = 0f, maxParticles = 64)
    val camera = FollowCameraComponent(targetName = "Hero")
    val rider = MountRiderComponent(mountTargetName = "Sled")
    val heroBody = FakeBodyHandle()
    val errors = mutableListOf<ScriptError>()
    val logs = mutableListOf<String>()
    private val mounts = MountSystem()
    private val components = mutableListOf<ScriptComponent>()

    init {
        scene.addChild(
            GameObject("Hero").addComponent(Transform()).addComponent(RigidBody3D(80f).apply { rawBody = heroBody })
                .addComponent(ragdoll).addComponent(rider),
        )
        scene.addChild(
            GameObject("Sled").addComponent(Transform())
                .addComponent(RigidBody3D(5f).apply { rawBody = FakeBodyHandle(Vector3f(3f, 0f, 4f), mass = 5f) }),
        )
        scene.addChild(GameObject("Puff").addComponent(Transform()).addComponent(puff))
        scene.addChild(GameObject("Camera").addComponent(Transform()).addComponent(camera))
        val director = GameObject("Director").addComponent(Transform())
        components += ScriptComponent(path).also { director.addComponent(it) }
        scene.addChild(director)
        mounts.init(scene)
    }

    /** Runs the two frames and checks what each one did. */
    fun run() {
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { scene },
            onError = { errors += it },
            logSink = { _, m -> logs += m.substringAfter("] ") },
            readSource = { if (it == path) source else null },
        )
        frame(runtime)
        assertEquals(emptyList<String>(), errors.map { it.message })
        assertEquals(RagdollState.RAGDOLL, ragdoll.state, "the ragdoll went limp")
        assertEquals(0, puff.runtime.pool.count, "the burst spawns on the particle update")
        ParticleSimulator.step(puff, puff.runtime, DT, Matrix4f())
        assertEquals(12, puff.runtime.pool.count, "the burst spawned its particles")
        assertFalse(puff.runtime.playing, "a burst does not start emission")
        assertEquals("Sled", camera.targetName, "the camera follows the sled")
        assertEquals(0.5f, camera.state.trauma, 1e-6f)
        assertTrue(rider.mounted, "the Hero got on the sled")
        assertEquals(3f, heroBody.location.x, 0.01f, "snapped onto the sled")

        frame(runtime)
        assertEquals(emptyList<String>(), errors.map { it.message })
        assertEquals(RagdollState.ANIMATED, ragdoll.state, "the ragdoll recovered")
        assertFalse(rider.mounted, "the Hero got off")
        assertEquals(
            listOf(
                "limp=true RAGDOLL again=false", "burst=true none=false", "target=Sled shake=true trauma=0.5",
                "mount=true mounted=false", "recover=true ANIMATED", "dismount=true twice=true mounted=true",
            ),
            logs,
        )
    }

    private fun frame(runtime: ScriptRuntime) {
        runtime.update(components, DT)
        mounts.update(DT)
    }

    companion object {
        const val DT = 1f / 60f

        /** The Kotlin Script version; Lua and TypeScript say the same lines. */
        const val KOTLIN = """
            onUpdate { ctx, _ ->
                val hero = ctx.scene.find("Hero")!!
                val ragdoll = hero.getComponent<ScriptRagdoll>()!!
                val rider = hero.getComponent<ScriptMountRider>()!!
                if (ctx.state["crashed"] == null) {
                    ctx.state["crashed"] = true
                    ctx.log.info("limp=" + ragdoll.goLimp() + " " + ragdoll.state + " again=" + ragdoll.goLimp())
                    val puff = ctx.scene.find("Puff")!!.getComponent<ScriptParticleEmitter>()!!
                    ctx.log.info("burst=" + puff.burst(12) + " none=" + puff.burst(0))
                    val cam = ctx.scene.find("Camera")!!.getComponent<ScriptFollowCamera>()!!
                    cam.target = ctx.scene.find("Sled")
                    ctx.log.info("target=" + cam.target?.name + " shake=" + cam.shake(0.5f) + " trauma=" + cam.trauma)
                    ctx.log.info("mount=" + rider.mount() + " mounted=" + rider.mounted)
                } else {
                    ctx.log.info("recover=" + ragdoll.recover() + " " + ragdoll.state)
                    ctx.log.info("dismount=" + rider.dismount() + " twice=" + rider.dismount() + " mounted=" + rider.mounted)
                }
            }
        """

        const val LUA = """
            function onUpdate(ctx, dt)
              local hero = ctx.scene.find("Hero")
              local ragdoll = hero.getComponent("Ragdoll")
              local rider = hero.getComponent("MountRider")
              if not crashed then
                crashed = true
                ctx.log.info("limp=" .. tostring(ragdoll.goLimp()) .. " " .. ragdoll.state .. " again=" .. tostring(ragdoll.goLimp()))
                local puff = ctx.scene.find("Puff").getComponent("ParticleEmitter")
                ctx.log.info("burst=" .. tostring(puff.burst(12)) .. " none=" .. tostring(puff.burst(0)))
                local cam = ctx.scene.find("Camera").getComponent("FollowCamera")
                cam.target = ctx.scene.find("Sled")
                ctx.log.info("target=" .. cam.target.name .. " shake=" .. tostring(cam.shake(0.5)) .. " trauma=" .. cam.trauma)
                ctx.log.info("mount=" .. tostring(rider.mount()) .. " mounted=" .. tostring(rider.mounted))
              else
                ctx.log.info("recover=" .. tostring(ragdoll.recover()) .. " " .. ragdoll.state)
                ctx.log.info("dismount=" .. tostring(rider.dismount()) .. " twice=" .. tostring(rider.dismount()) .. " mounted=" .. tostring(rider.mounted))
              end
            end
        """

        const val TYPESCRIPT = """
            let crashed = false;
            export function onUpdate(ctx: any, dt: number) {
              const hero = ctx.scene.find("Hero");
              const ragdoll = hero.getComponent("Ragdoll");
              const rider = hero.getComponent("MountRider");
              if (!crashed) {
                crashed = true;
                ctx.log.info("limp=" + ragdoll.goLimp() + " " + ragdoll.state + " again=" + ragdoll.goLimp());
                const puff = ctx.scene.find("Puff").getComponent("ParticleEmitter");
                ctx.log.info("burst=" + puff.burst(12) + " none=" + puff.burst(0));
                const cam = ctx.scene.find("Camera").getComponent("FollowCamera");
                cam.target = ctx.scene.find("Sled");
                ctx.log.info("target=" + cam.target.name + " shake=" + cam.shake(0.5) + " trauma=" + cam.trauma);
                ctx.log.info("mount=" + rider.mount() + " mounted=" + rider.mounted);
              } else {
                ctx.log.info("recover=" + ragdoll.recover() + " " + ragdoll.state);
                ctx.log.info("dismount=" + rider.dismount() + " twice=" + rider.dismount() + " mounted=" + rider.mounted);
              }
            }
        """
    }
}
