package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.CharacterActions
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.scheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

val TEMPLATES_WITH_ACTIONS: List<ProjectTemplate> =
    listOf(MarbleRunTemplate, TetrisTemplate, BigIslandTemplate, ParkourTemplate, RacingTemplate, FpsArenaTemplate)

private val SCRIPTS = mapOf(
    MarbleRunTemplate.ID to listOf(MarbleRunTemplate.SCRIPT_RESOURCE),
    TetrisTemplate.ID to listOf(
        TetrisTemplate.SCRIPT_RESOURCE, TetrisTemplate.MENU_RESOURCE, TetrisTemplate.GAME_OVER_RESOURCE,
    ),
    BigIslandTemplate.ID to listOf(BigIslandTemplate.SCRIPT_RESOURCE),
    ParkourTemplate.ID to listOf(ParkourTemplate.SCRIPT_RESOURCE),
    RacingTemplate.ID to listOf(RacingTemplate.SCRIPT_RESOURCE),
    FpsArenaTemplate.ID to listOf(FpsArenaTemplate.SCRIPT_RESOURCE),
)

/** Actions the engine reads for the template (its weapon holder), so no script does. */
private val READ_BY_ENGINE = mapOf(
    FpsArenaTemplate.ID to setOf(
        FpsArenaTemplate.FIRE_ACTION, FpsArenaTemplate.RELOAD_ACTION, FpsArenaTemplate.NEXT_ACTION,
    ),
)

private val RAW_INPUT = Regex("""\b(isKeyDown|isKeyPressed|isKeyReleased|isMouseButtonDown)\(""")
private val ACTION_READ = Regex("""\b(?:action|isActionDown|wasActionPressed)\(([^()]*(?:\([^()]*\)[^()]*)*)\)""")
private val STRING_VAL = Regex("""^val ([A-Z_]+) = "([^"]+)"$""", RegexOption.MULTILINE)
private val LITERAL = Regex(""""([^"]+)"""")
private val NAME = Regex("""\b[A-Z][A-Z_]*\b""")

/** The action ids a script reads: literals and top-level string vals passed to the action reads. */
private fun actionsRead(script: String): Set<String> {
    val vals = STRING_VAL.findAll(script).associate { it.groupValues[1] to it.groupValues[2] }
    return ACTION_READ.findAll(script).flatMap { read ->
        val arg = read.groupValues[1]
        LITERAL.findAll(arg).map { it.groupValues[1] } + NAME.findAll(arg).mapNotNull { vals[it.value] }
    }.toSet()
}

class TemplateInputActionsTest {

    private fun actions(template: ProjectTemplate): ProjectActionSet = requireNotNull(template.inputActions) { template.id }

    private fun scripts(template: ProjectTemplate): List<String> = SCRIPTS.getValue(template.id).map { path ->
        requireNotNull(ProjectTemplate::class.java.getResource(path)) { "missing $path" }.readText()
    }

    @Test
    fun theTemplatesActions_AreValid_AndClashWithNoEngineAction() {
        for (template in TEMPLATES_WITH_ACTIONS) {
            assertEquals(emptyList<Any>(), TemplateInput(actions(template)).issues, template.id)
            assertEquals(emptyList<Any>(), actions(template).validate(CharacterActions.ids.toSet()).issues, template.id)
            assertTrue(ProjectActionSet.DEFAULT_PATH in template.ownFiles, template.id)
        }
    }

    @Test
    fun everyAction_HasAKeyboardAndAGamepadDefault() {
        for (template in TEMPLATES_WITH_ACTIONS) {
            for (action in actions(template).actions) {
                val schemes = action.defaults.map { it.scheme() }.toSet()
                assertEquals(setOf(InputScheme.KEYBOARD_MOUSE, InputScheme.GAMEPAD), schemes, "${template.id} ${action.id}")
            }
        }
    }

    @Test
    fun theScripts_ReadNoRawKeys_AndReadExactlyTheTemplatesActions() {
        for (template in TEMPLATES_WITH_ACTIONS) {
            val sources = scripts(template)
            sources.forEach { assertEquals(null, RAW_INPUT.find(it)?.value, template.id) }
            assertEquals(
                actions(template).actions.map { it.id }.toSet() - READ_BY_ENGINE[template.id].orEmpty(),
                sources.flatMap(::actionsRead).toSet(),
                template.id,
            )
        }
    }

    @Test
    fun actionsRead_FollowsLiteralsAndStringVals() {
        val script = "val LEFT = \"t.left\"\nval RIGHT = \"t.right\"\n" +
            "input.isActionDown(if (moveDir < 0) LEFT else RIGHT)\nctx.input.action(\"t.drive\")\nisKeyDown(KEY_W)"
        assertEquals(setOf("t.left", "t.right", "t.drive"), actionsRead(script))
    }
}
