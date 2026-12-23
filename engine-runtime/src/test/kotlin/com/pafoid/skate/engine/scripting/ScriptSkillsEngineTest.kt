package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.gameplay.skills.ActiveSkill
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillSlots
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** `ctx.skills` on a headless engine: its own skills, systems and input, with no set-up call. */
class ScriptSkillsEngineTest {
    @TempDir
    lateinit var dir: File

    private val engine = Engine(referenceOnlyAssets = true).apply {
        logger.consoleSink = { _, _ -> }
        startHeadless()
        val dash = SkillDefinition("dash", "body", "dash", "dash", active = ActiveSkill(cooldown = 0.1f))
        skills.define(SkillSet(listOf(SkillTree("body", "body")), listOf(dash)))
    }

    @AfterTest
    fun cleanup() = engine.destroy()

    @Test
    fun Slot_ASkillUsedByThePlayerOrTheScriptReachesTheScript() {
        val script = File(dir, "Hero.lua").apply { writeText(SCRIPT) }
        val hero = GameObject("Hero").addComponent(Transform()).addComponent(InputStateComponent())
            .addComponent(SkillsComponent()).addComponent(ScriptComponent(script.path))
        val scene = Scene("Level").apply { addChild(hero) }
        engine.sceneManager.openScene(scene, forceSingle = true)
        engine.runtimePlaying = true
        scene.isRunning = true
        val scripting = requireNotNull(engine.systemManager.getSystem<ScriptingSystem>())
        val deadline = System.nanoTime() + COMPILE_LIMIT_NS
        do {
            step()
            Thread.sleep(1)
        } while (scripting.isCompiling && System.nanoTime() < deadline)
        step(4)

        val input = requireNotNull(engine.systemManager.getSystem<InputSystem>())
        input.scripted.set(SkillSlots.SLOT_1, 1f)
        step()
        input.scripted.set(SkillSlots.SLOT_1, 0f)
        step(2)

        val said = engine.logger.logs.map { it.message.substringAfter("] ") }
        assertEquals(listOf("T true", "T dash 1", "T dash 1"), said.filter { it.startsWith("T ") }, said.toString())
    }

    private fun step(times: Int = 1) = repeat(times) { engine.stepSimulation(STEP) }

    private companion object {
        const val STEP = 0.1f
        const val COMPILE_LIMIT_NS = 20_000_000_000L

        val SCRIPT = """
            function onCreate(ctx)
              ctx.skills.onActivated(function(skill, rank) ctx.log.info("T " .. skill .. " " .. rank) end)
              ctx.skills.grant("dash")
              ctx.skills.setSlot("skill.slot1", "dash")
              ctx.log.info("T " .. tostring(ctx.skills.activate("dash")))
            end
        """.trimIndent()
    }
}
