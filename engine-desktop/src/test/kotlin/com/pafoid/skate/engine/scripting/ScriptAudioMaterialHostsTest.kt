package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import org.joml.Vector3f
import org.joml.Vector4f
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Scripts of every language read, set and call the audio source and the material of their entity. */
class ScriptAudioMaterialHostsTest {
    private val audio = AudioComponent(volume = 0.5f).apply { isPlaying = true }
    private val material = Material(name = "paint").apply {
        baseColor.set(0.25f, 0.5f, 0.75f, 0.5f)
        emissiveFactor.set(0f, 0f, 2f)
    }

    private fun run(host: ScriptHost, path: String, source: String): List<String> {
        val script = ScriptComponent(path)
        GameObject("Radio").addComponent(Transform()).addComponent(audio)
            .addComponent(RenderComponent(material = material)).addComponent(script)
        val said = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val runtime = ScriptRuntime(
            ScriptHostRegistry().apply { register(host) },
            sceneRoot = { Scene() },
            onError = { errors += it.toString() },
            logSink = { _, message -> said += message.substringAfter("] ") },
            readSource = { source },
        )
        runtime.update(listOf(script), 1f / 60f)
        assertEquals(emptyList(), errors)
        return said
    }

    private fun checkAudio(said: List<String>) {
        assertEquals(listOf("read true true true", "set true true"), said)
        assertEquals(1f, audio.volume, "clamped to 1")
        assertTrue(audio.loops)
        assertEquals(AudioComponent.MAX_PITCH, audio.pitch, "clamped, and NaN ignored")
        assertTrue(audio.playRequested, "play() came last")
        assertFalse(audio.stopRequested || audio.pauseRequested)
    }

    private fun checkMaterial(said: List<String>) {
        assertEquals(listOf("read true true", "set true true"), said)
        assertEquals(Vector4f(1f, 0.5f, 0f, 0.25f), material.baseColor)
        assertEquals(Vector3f(0.5f, 1f, 0f), material.emissiveFactor)
    }

    @Test
    fun Kotlin_ReadsAndSetsTheAudioSource() = checkAudio(
        run(
            KotlinScriptHost(), "radio.kts",
            """
            onCreate { ctx ->
                val s = ctx.entity.getComponent<ScriptAudioSource>()!!
                ctx.log.info("read " + (s.volume == 0.5f) + " " + !s.loops + " " + s.isPlaying)
                s.volume = 3f
                s.loops = true
                s.pitch = 9f
                s.pitch = Float.NaN
                ctx.log.info("set " + (s.volume == 1f) + " " + s.loops)
                s.pause()
                s.stop()
                s.play()
            }
            """.trimIndent(),
        ),
    )

    private fun checkFade(said: List<String>) {
        assertEquals(listOf("at true"), said)
        audio.stepFade(1f)
        assertEquals(0.25f, audio.volume, 1e-5f, "half of a fade to 0 in 2 s")
        assertEquals(12f, audio.playbackPosition)
        assertEquals(1.5f, audio.pitch)
    }

    @Test
    fun Lua_FadesAndMovesTheAudioSource() = checkFade(
        run(
            LuaScriptHost(), "radio.lua",
            """
            function onCreate(ctx)
              local s = ctx.entity.getComponent("AudioSource")
              s.position = 12
              s.fadeTo(0, 2)
              s.pitch = s.pitch * 1.5
              ctx.log.info("at " .. tostring(s.position == 12))
            end
            """.trimIndent(),
        ),
    )

    @Test
    fun TypeScript_FadesAndMovesTheAudioSource() = typeScript { host ->
        checkFade(
            run(
                host, "radio.ts",
                """
                export function onCreate(ctx: any) {
                  const s = ctx.entity.getComponent("AudioSource");
                  s.position = 12;
                  s.fadeTo(0, 2);
                  s.pitch *= 1.5;
                  ctx.log.info("at " + (s.position === 12));
                }
                """.trimIndent(),
            ),
        )
    }

    @Test
    fun Kotlin_ReadsAndSetsTheMaterial() = checkMaterial(
        run(
            KotlinScriptHost(), "paint.kts",
            """
            onCreate { ctx ->
                val m = ctx.entity.getComponent<ScriptMaterial>()!!
                ctx.log.info("read " + (m.color == Vector4f(0.25f, 0.5f, 0.75f, 0.5f)) + " " + (m.emissive.z == 2f))
                m.color = Vector4f(1f, 0.5f, 0f, 1f)
                m.color = m.color.apply { w = 0.25f }
                m.emissive = Vector3f(0.5f, 0f, 0f)
                m.emissive = m.emissive.apply { y = 1f }
                ctx.log.info("set " + (m.color.w == 0.25f) + " " + (m.emissive.y == 1f))
            }
            """.trimIndent(),
        ),
    )

    @Test
    fun Lua_ReadsAndSetsTheMaterial_AndAFieldWriteIsStored() = checkMaterial(
        run(
            LuaScriptHost(), "paint.lua",
            """
            function onCreate(ctx)
              local m = ctx.entity.getComponent("Material")
              local c = m.color
              ctx.log.info("read " .. tostring(c.x == 0.25 and c.y == 0.5 and c.z == 0.75 and c.w == 0.5) .. " " .. tostring(m.emissive.z == 2))
              m.color = { x = 1, y = 0.5, z = 0 }
              local opaque = m.color.w == 1
              m.color.w = 0.25
              m.emissive = { x = 0.5, y = 0, z = 0 }
              m.emissive.y = 1
              ctx.log.info("set " .. tostring(opaque and m.color.w == 0.25) .. " " .. tostring(m.emissive.y == 1))
            end
            """.trimIndent(),
        ),
    )

    @Test
    fun TypeScript_ReadsAndSetsTheMaterial_AndAFieldWriteIsStored() = typeScript { host ->
        checkMaterial(
            run(
                host, "paint.ts",
                """
                export function onCreate(ctx: any) {
                  const m = ctx.entity.getComponent("Material");
                  const c = m.color;
                  ctx.log.info("read " + (c.x === 0.25 && c.y === 0.5 && c.z === 0.75 && c.w === 0.5) + " " + (m.emissive.z === 2));
                  m.color = { x: 1, y: 0.5, z: 0 };
                  const opaque = m.color.w === 1;
                  m.color.w = 0.25;
                  m.emissive = { x: 0.5, y: 0, z: 0 };
                  m.emissive.y = 1;
                  ctx.log.info("set " + (opaque && m.color.w === 0.25) + " " + (m.emissive.y === 1));
                }
                """.trimIndent(),
            ),
        )
    }

    private fun typeScript(check: (ScriptHost) -> Unit) {
        val host = TypeScriptHost()
        try {
            check(host)
        } finally {
            host.close()
        }
    }
}
