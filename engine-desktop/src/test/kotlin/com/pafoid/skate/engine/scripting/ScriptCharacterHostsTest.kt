package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.SwimComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.ecs.systems.CharacterStatusSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.gameplay.Posture
import com.pafoid.skate.engine.gameplay.ground.GroundInfo
import com.pafoid.skate.engine.gameplay.swim.SwimState
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusal
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusalReason
import com.pafoid.skate.engine.gameplay.traversal.TraversalState
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.util.concurrent.Executor
import kotlin.test.assertEquals

/** Scripts read what a character is doing, hear each change once and learn why a move was refused. */
class ScriptCharacterHostsTest {

    enum class Language(val path: String, val source: String, val host: () -> ScriptHost) {
        KOTLIN(
            "hud.kts",
            """
            var runner: ScriptCharacter? = null
            fun now() = runner?.let { "now ${'$'}{it.traversal} ${'$'}{it.posture} ${'$'}{it.swim} ${'$'}{it.grounded}" }
            onCreate { ctx ->
                runner = ctx.scene.find("Runner")?.getComponent(ScriptCharacter::class)
                ctx.log.info(now() ?: "none")
                ctx.log.info("wall ${'$'}{ctx.scene.find("Wall")?.getComponent(ScriptCharacter::class) == null}")
                for (what in listOf("traversal", "posture", "swim")) ctx.events.on("character." + what) { e ->
                    val c = e as Map<*, *>
                    ctx.log.info("${'$'}{(c["character"] as ScriptEntity).name} ${'$'}what ${'$'}{c["from"]} ${'$'}{c["to"]}")
                    ctx.log.info(now() ?: "none")
                }
                ctx.events.on("character.grounded") { e -> ctx.log.info("grounded ${'$'}{(e as Map<*, *>)["grounded"]}") }
                ctx.events.on("character.move_refused") { e ->
                    val c = e as Map<*, *>
                    ctx.log.info("refused ${'$'}{c["move"]} ${'$'}{c["reason"]}")
                }
            }
            """.trimIndent(),
            ::KotlinScriptHost,
        ),
        LUA(
            "hud.lua",
            """
            local runner
            local function now()
              return "now " .. runner.traversal .. " " .. runner.posture .. " " .. runner.swim .. " " .. tostring(runner.grounded)
            end
            function onCreate(ctx)
              runner = ctx.scene.find("Runner").getComponent("Character")
              ctx.log.info(now())
              ctx.log.info("wall " .. tostring(ctx.scene.find("Wall").getComponent("Character") == nil))
              for _, what in ipairs({ "traversal", "posture", "swim" }) do
                ctx.events.on("character." .. what, function(c)
                  ctx.log.info(c.character.name .. " " .. what .. " " .. c.from .. " " .. c.to)
                  ctx.log.info(now())
                end)
              end
              ctx.events.on("character.grounded", function(c) ctx.log.info("grounded " .. tostring(c.grounded)) end)
              ctx.events.on("character.move_refused", function(c) ctx.log.info("refused " .. c.move .. " " .. c.reason) end)
            end
            """.trimIndent(),
            ::LuaScriptHost,
        ),
        TYPESCRIPT(
            "hud.ts",
            """
            export function onCreate(ctx: any) {
              const runner = ctx.scene.find("Runner").getComponent("Character");
              const now = () => "now " + [runner.traversal, runner.posture, runner.swim, runner.grounded].join(" ");
              ctx.log.info(now());
              ctx.log.info("wall " + !ctx.scene.find("Wall").getComponent("Character"));
              for (const what of ["traversal", "posture", "swim"]) {
                ctx.events.on("character." + what, (c: any) => {
                  ctx.log.info(c.character.name + " " + what + " " + c.from + " " + c.to);
                  ctx.log.info(now());
                });
              }
              ctx.events.on("character.grounded", (c: any) => ctx.log.info("grounded " + c.grounded));
              ctx.events.on("character.move_refused", (c: any) => ctx.log.info("refused " + c.move + " " + c.reason));
            }
            """.trimIndent(),
            ::TypeScriptHost,
        ),
    }

    private class World(language: Language) : AutoCloseable {
        val locomotion = LocomotionComponent()
        val traversal = TraversalComponent()
        val swim = SwimComponent()
        val ground = GroundStateComponent().apply { ground = STANDING }
        private val logger = LoggerService()
        private val host = language.host()
        private val systems: List<System>
        private var read = 0

        init {
            val events = EventSystem()
            val runner = GameObject("Runner").addComponent(Transform()).addComponent(PlayerController())
                .addComponent(ground).addComponent(locomotion).addComponent(traversal).addComponent(swim)
            val hud = GameObject("Hud").addComponent(Transform()).addComponent(ScriptComponent(language.path))
            val scene = Scene("Level1")
            listOf(runner, GameObject("Wall").addComponent(Transform()), hud).forEach(scene::addChild)
            val scripting = ScriptingSystem(
                logger, events,
                compileExecutor = Executor(Runnable::run),
                readBytes = { if (it == language.path) language.source.toByteArray() else null },
                hosts = ScriptHostRegistry().apply { register(host) },
            )
            systems = listOf(CharacterStatusSystem(events), scripting)
            systems.forEach { it.init(scene) }
            scene.isRunning = true
        }

        /** What the script said during [frames] frames. */
        fun play(frames: Int = 10): List<String> {
            repeat(frames) { systems.forEach { it.update(1f / 60f) } }
            val said = logger.logs.map { it.message.substringAfter("] ") }
            return said.drop(read).also { read = said.size }
        }

        override fun close() = host.close()
    }

    @ParameterizedTest
    @EnumSource
    fun AScript_ReadsTheCharacter_HearsEachChangeOnce_AndWhyAMoveWasRefused(language: Language) {
        World(language).use { world ->
            assertEquals(listOf("now NONE STAND NONE true", "wall true"), world.play())

            world.locomotion.posture = Posture.CROUCH
            assertEquals(listOf("Runner posture STAND CROUCH", "now NONE CROUCH NONE true"), world.play())

            world.locomotion.posture = Posture.STAND
            world.locomotion.balancing = true
            assertEquals(listOf("Runner posture CROUCH BALANCE", "now NONE BALANCE NONE true"), world.play())

            world.locomotion.balancing = false
            assertEquals(listOf("Runner posture BALANCE STAND", "now NONE STAND NONE true"), world.play())

            world.traversal.refusal = MoveRefusal(TraversalState.GRAB, MoveRefusalReason.TOO_HIGH, pressed = true)
            assertEquals(listOf("refused GRAB TOO_HIGH"), world.play())

            world.traversal.state = TraversalState.VAULT
            assertEquals(
                listOf("Runner traversal NONE VAULT", "now VAULT STAND NONE false", "grounded false"), world.play(),
            )

            world.traversal.state = TraversalState.NONE
            world.swim.state = SwimState.TREAD
            assertEquals(
                listOf(
                    "Runner traversal VAULT NONE", "now NONE STAND TREAD false",
                    "Runner swim NONE TREAD", "now NONE STAND TREAD false",
                ),
                world.play(),
            )
        }
    }

    private companion object {
        val STANDING = GroundInfo(found = true, distance = 0f, grounded = true, walkable = true)
    }
}
