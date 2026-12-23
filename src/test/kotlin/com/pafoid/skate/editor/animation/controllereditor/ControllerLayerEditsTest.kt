package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.editor.commands.animation.ControllerEditCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimatorMaskDef
import com.pafoid.skate.engine.animation.graph.ControllerProblem
import com.pafoid.skate.engine.animation.graph.LayerBlend
import com.pafoid.skate.engine.animation.graph.LayerDef
import com.pafoid.skate.engine.animation.graph.MaskPreset
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ControllerLayerEditsTest {
    @TempDir lateinit var project: File

    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val commands = mutableListOf<ControllerEditCommand>()

    private val asset = AnimationControllerAsset("c", "idle", listOf(StateDef("idle", ""), StateDef("move", "")))

    private fun opened(a: AnimationControllerAsset = asset): AnimatorWindowController {
        val w = AnimatorWindowController(
            execute = { (it as? ControllerEditCommand)?.let(commands::add); undo.executeCommand(it) },
            resolve = { p ->
                when {
                    File(p).isFile -> ResolvedController(p, File(p), File(p).readText())
                    p == Assets.Configs.SKATER_CONTROLLER ->
                        ResolvedController(p, null, CharacterConfigs.readText(p).orFail())
                    else -> null
                }
            },
        )
        val file = File(project, "c.controller.json").apply { writeText(a.toJson()) }
        assertTrue(w.open(file.absolutePath))
        return w
    }

    @Test
    fun Acceptance_AddALayer_ChangeItsMaskAndWeight_ThenUndoEachStep() {
        val w = opened()
        val name = w.layers.add()
        assertEquals("New Layer", name)
        val added = w.asset.orFail().layers.single()
        assertEquals(ControllerLayerEdits.OFF_STATE, added.defaultState)
        assertEquals(setOf(ControllerLayerEdits.OFF_STATE), added.offStates, "a new layer starts switched off")

        val arms = AnimatorMaskDef(MaskPreset.SUBTREE, "LeftArm")
        assertTrue(w.layers.setMask(name.orFail(), arms))
        assertTrue(w.layers.setWeight(name, 0.4f))
        assertEquals(arms, w.asset.orFail().layers.single().mask)
        assertEquals(0.4f, w.asset.orFail().layers.single().weight)
        assertEquals(3, undo.getUndoCount(), "one undo step per change")
        assertEquals(listOf(ControllerAction.ADD_LAYER, ControllerAction.SET_LAYER, ControllerAction.SET_LAYER), commands.map { it.action })

        undo.undo()
        assertEquals(1f, w.asset.orFail().layers.single().weight)
        assertEquals(arms, w.asset.orFail().layers.single().mask)
        undo.undo()
        assertEquals(AnimatorMaskDef(), w.asset.orFail().layers.single().mask)
        undo.undo()
        assertTrue(w.asset.orFail().layers.isEmpty())
        assertFalse(w.document.orFail().dirty, "back to the saved controller")
        undo.redo(); undo.redo(); undo.redo()
        assertEquals(added.copy(mask = arms, weight = 0.4f), w.asset.orFail().layers.single())
    }

    @Test
    fun BlendRenameMoveAndRemove_AreUndoable() {
        val w = opened()
        val a = w.layers.add().orFail()
        val b = w.layers.add().orFail()
        assertEquals("New Layer 2", b, "a free name")
        assertTrue(w.layers.setBlend(a, LayerBlend.ADDITIVE))
        assertTrue(w.layers.rename(a, "  Aim "))
        assertEquals(listOf("Aim", "New Layer 2"), w.layers.layers().map { it.name })
        assertEquals(LayerBlend.ADDITIVE, w.layers.layers().first().blend)

        assertTrue(w.layers.move("Aim", 1))
        assertEquals(listOf("New Layer 2", "Aim"), w.layers.layers().map { it.name })
        assertFalse(w.layers.move("Aim", 1), "already last")
        assertFalse(w.layers.move("New Layer 2", -1), "already first")

        assertTrue(w.layers.remove("Aim"))
        assertEquals(listOf("New Layer 2"), w.layers.layers().map { it.name })
        undo.undo()
        assertEquals(listOf("New Layer 2", "Aim"), w.layers.layers().map { it.name })
        undo.undo()
        assertEquals(listOf("Aim", "New Layer 2"), w.layers.layers().map { it.name })
    }

    @Test
    fun RefusedEdits_AddNoHistory_AndSayWhy() {
        val w = opened()
        val a = w.layers.add().orFail()
        val b = w.layers.add().orFail()
        val before = undo.getUndoCount()
        assertFalse(w.layers.rename(b, a), "duplicate name")
        assertEquals(ControllerProblem.LAYER_NAME_TAKEN.messageKey, w.message)
        assertFalse(w.layers.rename(a, "  "), "blank name")
        assertEquals(ControllerProblem.LAYER_NAME_BLANK.messageKey, w.message)
        assertFalse(w.layers.setWeight("missing", 0.5f), "unknown layer")
        assertEquals(ControllerProblem.UNKNOWN_LAYER.messageKey, w.message)
        assertFalse(w.layers.setWeight(a, 1f), "unchanged")
        assertEquals(before, undo.getUndoCount())

        assertFalse(w.layers.setWeight(a, 3f), "clamped to the 1 it already has")
        assertTrue(w.layers.setWeight(a, 0.5f))
        assertNull(w.message)
    }

    @Test
    fun WeightIsClampedToZeroToOne() {
        val w = opened()
        val a = w.layers.add().orFail()
        assertTrue(w.layers.setWeight(a, -2f))
        assertEquals(0f, w.layers.layers().single().weight)
        assertFalse(w.layers.setWeight(a, Float.NaN))
        assertTrue(w.asset.orFail().issues(emptySet()).none { "weight" in it })
    }

    @Test
    fun ExistingLayers_AreKept_AndABuiltInControllerIsReadOnly() {
        val layer = LayerDef("Upper", "Off", listOf(StateDef("Off", ""), StateDef("Wave", "wave")), mask = AnimatorMaskDef(MaskPreset.UPPER_BODY))
        val w = opened(asset.copy(layers = listOf(layer)))
        assertEquals(listOf(layer), w.layers.layers())
        assertTrue(w.layers.setWeight("Upper", 0.5f))
        assertEquals(layer.states, w.layers.layers().single().states, "the layer's states are untouched")

        assertTrue(w.open(Assets.Configs.SKATER_CONTROLLER))
        val count = undo.getUndoCount()
        assertNull(w.layers.add())
        assertEquals(count, undo.getUndoCount())
    }
}
