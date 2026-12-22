package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.engine.animation.graph.AnimEventDef
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.Blend1DChild
import com.pafoid.skate.engine.animation.graph.Blend1DDef
import com.pafoid.skate.engine.animation.graph.Blend2DDef
import com.pafoid.skate.engine.animation.graph.BoneTiltDef
import com.pafoid.skate.engine.animation.graph.ClipRef
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.ControllerEditor
import com.pafoid.skate.engine.animation.graph.ControllerException
import com.pafoid.skate.engine.animation.graph.ControllerProblem
import com.pafoid.skate.engine.animation.graph.LayerDef
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.StringManager
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.io.File

class ControllerMessagesTest {

    private val tree = Blend1DDef("speed", listOf(Blend1DChild(0f, ClipRef("walk"))))
    private val layer = LayerDef("Aim", "off", listOf(StateDef("off", "")))
    private val asset = AnimationControllerAsset(
        "hero", "ride", listOf(StateDef("ride", "loco", ik = mapOf("legs" to 1f, "look" to 1f)), StateDef("jump", "")),
        transitions = listOf(TransitionDef(null, "jump", listOf(TransitionCondition("go", ConditionOp.TRUE)))),
        motions = mapOf("loco" to tree, "other" to ClipRef("walk")),
        parameters = listOf(ParameterDef("go", ParameterType.BOOL), ParameterDef("speed", ParameterType.FLOAT)),
        tilts = listOf(BoneTiltDef(bone = "Spine", parameter = "go")),
        layers = listOf(layer),
    )

    private class Refusal(val names: List<String>, val change: ControllerEditor.() -> Unit)

    private fun refused(vararg names: String, change: ControllerEditor.() -> Unit) = Refusal(names.toList(), change)

    private val refusals: Map<ControllerProblem, Refusal> = mapOf(
        ControllerProblem.CONTROLLER_NAME_BLANK to refused { setName(" ") },
        ControllerProblem.NO_STATES to refused { removeState("jump"); removeState("ride") },
        ControllerProblem.UNKNOWN_STATE to refused("ghost") { removeState("ghost") },
        ControllerProblem.STATE_NAME_BLANK to refused { renameState("ride", " ") },
        ControllerProblem.STATE_NAME_TAKEN to refused("jump") { addState(StateDef("jump", "")) },
        ControllerProblem.UNKNOWN_DEFAULT_STATE to refused("ghost") { setDefaultState("ghost") },
        ControllerProblem.UNKNOWN_TRANSITION to refused("7") { moveTransition(0, 7) },
        ControllerProblem.TRANSITION_STATE_UNKNOWN to refused("ghost") {
            addTransition(TransitionDef("ride", "ghost"))
        },
        ControllerProblem.UNKNOWN_EVENT to refused("ride", "4") {
            addEvent("ride", AnimEventDef(0f, "step"))
            removeEvent("ride", 4)
        },
        ControllerProblem.UNKNOWN_PARAMETER to refused("ghost") { renameParameter("ghost", "x") },
        ControllerProblem.PARAMETER_NAME_BLANK to refused { renameParameter("go", " ") },
        ControllerProblem.PARAMETER_NAME_TAKEN to refused("speed") { renameParameter("go", "speed") },
        ControllerProblem.PARAMETER_NAME_CHANGED to refused("go") { updateParameter("go") { it.copy(name = "x") } },
        ControllerProblem.PARAMETER_USED to refused("go", "-> jump", "Spine") { removeParameter("go") },
        ControllerProblem.IK_CHAIN_BLANK to refused { setIkWeight("ride", " ", 1f) },
        ControllerProblem.UNKNOWN_IK_WEIGHT to refused("ride", "ghost") { removeIkWeight("ride", "ghost") },
        ControllerProblem.IK_WEIGHT_TAKEN to refused("ride", "look") { renameIkWeight("ride", "legs", "look") },
        ControllerProblem.UNKNOWN_MOTION to refused("ghost") { renameMotion("ghost", "x") },
        ControllerProblem.MOTION_NAME_BLANK to refused { renameMotion("loco", " ") },
        ControllerProblem.MOTION_NAME_TAKEN to refused("other") { renameMotion("loco", "other") },
        ControllerProblem.MOTION_USED to refused("loco", "ride") { removeMotion("loco") },
        ControllerProblem.MOTION_OF_OTHER_KIND to refused("loco") {
            updateMotion("loco", Blend2DDef::class.java) { it }
        },
        ControllerProblem.BLEND_TREE_EMPTY to refused("speed") {
            updateMotion("loco", Blend1DDef::class.java) { it.withoutChild(0) }
        },
        ControllerProblem.UNKNOWN_LAYER to refused("ghost") { ControllerProblem.UNKNOWN_LAYER.refuse("ghost") },
        ControllerProblem.LAYER_NAME_BLANK to refused { layer.copy(name = " ") },
        ControllerProblem.LAYER_NAME_TAKEN to refused("Aim") { asset.copy(layers = listOf(layer, layer)) },
        ControllerProblem.LAYER_STATE_NAME_TAKEN to refused("Aim", "off") {
            layer.copy(states = layer.states + layer.states)
        },
        ControllerProblem.LAYER_DEFAULT_STATE_UNKNOWN to refused("Aim", "ghost") { layer.copy(defaultState = "ghost") },
        ControllerProblem.LAYER_TRANSITION_STATE_UNKNOWN to refused("Aim", "ghost") {
            layer.copy(transitions = listOf(TransitionDef("off", "ghost")))
        },
    )

    private fun strings(locale: String) = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
        setLocale(locale)
    }

    private val english = strings("en")
    private val french = strings("fr")

    private fun opened(): AnimatorWindowController {
        val text = asset.toJson()
        return AnimatorWindowController(execute = {}, resolve = { ResolvedController(it, File(it), text) })
            .apply { assertTrue(open("hero.controller.json")) }
    }

    @Test
    fun EveryProblem_HasARefusalHere() = assertEquals(ControllerProblem.entries.toSet(), refusals.keys)

    @TestFactory
    fun RefusedEdits_ShowTheirReasonInEnglishAndFrench(): List<DynamicTest> = refusals.map { (problem, refusal) ->
        dynamicTest(problem.name) {
            val w = opened()
            assertFalse(w.editWhole(ControllerAction.SET_CONTROLLER, refusal.change))
            assertEquals(problem.messageKey, w.message)
            assertTrue(english.hasString(problem.messageKey) && french.hasString(problem.messageKey))
            val en = w.messageText(english).orEmpty()
            val fr = w.messageText(french).orEmpty()
            assertNotEquals(en, fr)
            val editor = ControllerEditor(asset)
            val refused = assertThrows(ControllerException::class.java) { editor.apply(refusal.change) }
            val log = refused.message.orEmpty()
            for (text in listOf(en, fr, log)) {
                assertFalse(text.isBlank() || "%s" in text, text)
                refusal.names.forEach { assertTrue(it in text, "$it in: $text") }
            }
        }
    }

    @Test
    fun AParameterInUse_NamesItsUsesInTheEditorLanguage() {
        val w = opened()
        assertFalse(w.parameterEdits.remove("go"))
        assertEquals(
            """The parameter "go" is still used by: Any State -> jump, Tilt of Spine""",
            w.messageText(english),
        )
        assertEquals(
            "Le paramètre « go » est encore utilisé par : N'importe quel état -> jump, Inclinaison de Spine",
            w.messageText(french),
        )
    }

    @Test
    fun AnInvalidControllerFile_IsRefusedInTheEditorLanguage() {
        val text = asset.toJson().replace(Regex(""""defaultState"\s*:\s*"ride""""), """"defaultState": "ghost"""")
        val w = AnimatorWindowController(execute = {}, resolve = { ResolvedController(it, null, text) })
        assertFalse(w.open("hero.controller.json"))
        assertEquals("L'état par défaut « ghost » n'existe pas.", w.messageText(french))
    }
}
