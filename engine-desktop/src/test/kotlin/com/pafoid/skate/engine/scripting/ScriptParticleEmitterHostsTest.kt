package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EmissionShape
import com.pafoid.skate.engine.ecs.components.ParticleEmitter
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.render.particles.ParticleSimulator
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Matrix4f
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals

/** Scripts of every language change how an emitter's new particles look and move, within the inspector's limits. */
class ScriptParticleEmitterHostsTest {
    private val emitter = ParticleEmitter(playOnStart = false, emissionRate = 0f, shape = EmissionShape.POINT, seed = 7)

    private fun check(host: ScriptHost, path: String, source: String) {
        val script = ScriptComponent(path)
        val scene = Scene("effects")
        scene.addChild(GameObject("Puff").addComponent(Transform()).addComponent(emitter))
        scene.addChild(GameObject("Director").addComponent(Transform()).addComponent(script))
        val said = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { scene },
            onError = { errors += it.toString() },
            logSink = { _, message -> said += message.substringAfter("] ") },
            readSource = { source },
        )
        runtime.update(listOf(script), DT)
        assertEquals(emptyList(), errors)
        assertEquals(listOf("read true true true"), said)
        checkNewParticles()
    }

    private fun checkNewParticles() {
        ParticleSimulator.step(emitter, emitter.runtime, DT, Matrix4f())
        val pool = emitter.runtime.pool
        assertEquals(BURST, pool.count)
        repeat(BURST) { i ->
            val speed = sqrt(pool.velX[i] * pool.velX[i] + pool.velY[i] * pool.velY[i] + pool.velZ[i] * pool.velZ[i])
            assertEquals(6f, speed, 1e-4f, "speed of particle $i")
            assertEquals(4f, pool.life[i], "life of particle $i")
        }
        assertEquals(Vector4f(1f, 0.5f, 0f, 0.25f), ParticleSimulator.colorAt(emitter, 0f, Vector4f()))
        assertEquals(Vector4f(0f, 0.25f, 1f, 1f), ParticleSimulator.colorAt(emitter, 1f, Vector4f()))
        assertEquals(0.75f, ParticleSimulator.sizeAt(emitter, 0f))
        assertEquals(1.5f, ParticleSimulator.sizeAt(emitter, 1f))
        assertEquals(0.5f, emitter.endSpeedScale)
        assertEquals(Vector3f(0f, -4f, 1f), emitter.gravity)
        assertEquals(true, emitter.lit)
        assertEquals(2.5f, emitter.litBrightness)
    }

    @Test
    fun Kotlin_NewParticlesHaveTheValuesSet() = check(
        KotlinScriptHost(), "puff.kts",
        """
        onCreate { ctx ->
            val p = ctx.scene.find("Puff")!!.getComponent<ScriptParticleEmitter>()!!
            val read = p.startSize == 0.3f && p.endSize == 0.1f && p.speedMin == 1f && p.speedMax == 2f &&
                p.lifetimeMin == 1f && p.lifetimeMax == 2f && p.endSpeedScale == 1f && !p.lit &&
                p.litBrightness == 1f
            p.startColor = Vector4f(5f, 0.5f, -1f, 1f)
            val clamped = p.startColor == Vector4f(1f, 0.5f, 0f, 1f)
            p.startColor = p.startColor.apply { w = 0.25f }
            p.endColor = Vector4f(0f, 0.25f, 1f, 1f)
            p.endColor = Vector4f(Float.NaN, 0f, 0f, 1f)
            p.startSize = 0.75f
            p.startSize = Float.NaN
            p.endSize = 1.5f
            p.speedMin = 6f
            p.speedMax = 6f
            p.speedMax = Float.POSITIVE_INFINITY
            p.endSpeedScale = 0.5f
            p.lifetimeMin = 4f
            p.lifetimeMax = 4f
            p.gravity = Vector3f(0f, -4f, 0f)
            p.gravity = p.gravity.apply { z = 1f }
            p.gravity = Vector3f(0f, Float.NaN, 0f)
            p.lit = true
            p.litBrightness = 2.5f
            p.litBrightness = -1f
            p.litBrightness = Float.NaN
            ctx.log.info("read " + (read && p.lit) + " " + clamped + " " + p.burst($BURST))
        }
        """.trimIndent(),
    )

    @Test
    fun Lua_NewParticlesHaveTheValuesSet() = check(
        LuaScriptHost(), "puff.lua",
        """
        function onCreate(ctx)
          local p = ctx.scene.find("Puff").getComponent("ParticleEmitter")
          local read = math.abs(p.startSize - 0.3) < 1e-6 and math.abs(p.endSize - 0.1) < 1e-6 and p.speedMin == 1
            and p.speedMax == 2 and p.lifetimeMin == 1 and p.lifetimeMax == 2 and p.endSpeedScale == 1
            and p.lit == false and p.litBrightness == 1
          p.startColor = { x = 5, y = 0.5, z = -1 }
          local c = p.startColor
          local clamped = c.x == 1 and c.y == 0.5 and c.z == 0 and c.w == 1
          p.startColor.w = 0.25
          p.endColor = { x = 0, y = 0.25, z = 1 }
          p.endColor = { x = 0 / 0, y = 0, z = 0 }
          p.startSize = 0.75
          p.startSize = 0 / 0
          p.endSize = 1.5
          p.speedMin = 6
          p.speedMax = 6
          p.speedMax = math.huge
          p.endSpeedScale = 0.5
          p.lifetimeMin = 4
          p.lifetimeMax = 4
          p.gravity = { x = 0, y = -4, z = 0 }
          p.gravity.z = 1
          p.gravity = { x = 0, y = 0 / 0, z = 0 }
          p.lit = true
          p.litBrightness = 2.5
          p.litBrightness = -1
          p.litBrightness = 0 / 0
          ctx.log.info("read " .. tostring(read and p.lit) .. " " .. tostring(clamped) .. " " .. tostring(p.burst($BURST)))
        end
        """.trimIndent(),
    )

    @Test
    fun TypeScript_NewParticlesHaveTheValuesSet() {
        val host = TypeScriptHost()
        try {
            check(
                host, "puff.ts",
                """
                export function onCreate(ctx: any) {
                  const p = ctx.scene.find("Puff").getComponent("ParticleEmitter");
                  const near = (a: number, b: number) => Math.abs(a - b) < 1e-6;
                  const read = near(p.startSize, 0.3) && near(p.endSize, 0.1) && p.speedMin === 1 && p.speedMax === 2
                    && p.lifetimeMin === 1 && p.lifetimeMax === 2 && p.endSpeedScale === 1
                    && p.lit === false && p.litBrightness === 1;
                  p.startColor = { x: 5, y: 0.5, z: -1 };
                  const c = p.startColor;
                  const clamped = c.x === 1 && c.y === 0.5 && c.z === 0 && c.w === 1;
                  p.startColor.w = 0.25;
                  p.endColor = { x: 0, y: 0.25, z: 1 };
                  p.endColor = { x: NaN, y: 0, z: 0 };
                  p.startSize = 0.75;
                  p.startSize = NaN;
                  p.endSize = 1.5;
                  p.speedMin = 6;
                  p.speedMax = 6;
                  p.speedMax = Infinity;
                  p.endSpeedScale = 0.5;
                  p.lifetimeMin = 4;
                  p.lifetimeMax = 4;
                  p.gravity = { x: 0, y: -4, z: 0 };
                  p.gravity.z = 1;
                  p.gravity = { x: 0, y: NaN, z: 0 };
                  p.lit = true;
                  p.litBrightness = 2.5;
                  p.litBrightness = -1;
                  p.litBrightness = NaN;
                  ctx.log.info("read " + (read && p.lit) + " " + clamped + " " + p.burst($BURST));
                }
                """.trimIndent(),
            )
        } finally {
            host.close()
        }
    }

    private companion object {
        const val BURST = 5
        const val DT = 1f / 60f
    }
}
