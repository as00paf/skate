package com.pafoid.skate.editor.animation.controllereditor

import com.pafoid.skate.editor.commands.animation.ControllerAction
import com.pafoid.skate.editor.commands.animation.ControllerEditCommand
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.animation.graph.ANY_STATE_NODE
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.ConditionOp
import com.pafoid.skate.engine.animation.graph.LayerDef
import com.pafoid.skate.engine.animation.graph.NodePos
import com.pafoid.skate.engine.animation.graph.ParameterDef
import com.pafoid.skate.engine.animation.graph.ParameterType
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.animation.graph.TransitionCondition
import com.pafoid.skate.engine.animation.graph.TransitionDef
import com.pafoid.skate.engine.animation.graph.animationControllerFromJson
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LayerGraphEditingTest {
    @TempDir lateinit var project: File

    private val undo = UndoRedoManager(mockk(relaxed = true), mockk(relaxed = true))
    private val commands = mutableListOf<ControllerEditCommand>()

    private val aim = LayerDef("Aim", "Off", listOf(StateDef("Off", ""), StateDef("Aiming", "aim")),
        listOf(TransitionDef("Off", "Aiming", listOf(TransitionCondition("aiming", ConditionOp.TRUE)))))
    private val asset = AnimationControllerAsset(
        "c", "idle", listOf(StateDef("idle", "idle"), StateDef("run", "run")),
        listOf(TransitionDef("idle", "run", listOf(TransitionCondition("speed", ConditionOp.GREATER, 1f)))),
        parameters = listOf(ParameterDef("speed", ParameterType.FLOAT), ParameterDef("aiming", ParameterType.BOOL)),
        layout = mapOf("idle" to NodePos(0f, 0f)),
        layers = listOf(aim),
    )
    private lateinit var file: File

    private fun opened(): AnimatorWindowController {
        val w = AnimatorWindowController(
            execute = { (it as? ControllerEditCommand)?.let(commands::add); undo.executeCommand(it) },
            resolve = { p -> if (File(p).isFile) ResolvedController(p, File(p), File(p).readText()) else null },
        )
        file = File(project, "c.controller.json").apply { writeText(asset.toJson()) }
        assertTrue(w.open(file.absolutePath))
        return w
    }

    private fun layer(w: AnimatorWindowController, name: String = "Aim") = w.fullAsset.orFail().layers.single { it.name == name }

    @Test
    fun Acceptance_AddAStateAndATransitionToALayer_ThenUndoThem() {
        val w = opened()
        w.showGraph("Aim")
        assertEquals("Aim", w.graph)
        assertEquals(
            listOf("Off", "Aiming"),
            w.asset.orFail().states.map { it.name },
            "the graph shows the layer's states",
        )
        assertEquals("Off", w.asset.orFail().defaultState)

        val added = w.addState(NodePos(300f, 120f), "Wave")
        assertEquals("Wave", added)
        w.transitions.startConnect("Aiming")
        val index = w.transitions.connectTo("Wave")
        assertNotNull(index)

        assertEquals(listOf("Off", "Aiming", "Wave"), layer(w).states.map { it.name }, "the state went into the layer")
        assertEquals(TransitionDef("Aiming", "Wave", hasExitTime = true), layer(w).transitions.last())
        assertEquals(asset.states, w.fullAsset.orFail().states, "the base states are untouched")
        assertEquals(asset.transitions, w.fullAsset.orFail().transitions)
        assertEquals(
            NodePos(300f, 120f),
            w.fullAsset.orFail().layout["@Aim/Wave"],
            "its box position is stored under the layer",
        )
        assertNull(w.fullAsset.orFail().layout["Wave"])
        assertEquals(listOf(ControllerAction.ADD_STATE, ControllerAction.ADD_TRANSITION), commands.map { it.action })

        undo.undo()
        assertEquals(aim.transitions, layer(w).transitions)
        undo.undo()
        assertEquals(aim, layer(w))
        assertEquals(asset, w.fullAsset, "back to the file")
        assertFalse(w.document.orFail().dirty)
        undo.redo(); undo.redo()
        assertEquals(3, layer(w).states.size)
        assertEquals(2, layer(w).transitions.size)

        assertTrue(w.save())
        val read = animationControllerFromJson(file.readText())
        assertEquals(layer(w), read.layers.single())
        assertEquals(NodePos(300f, 120f), read.layout["@Aim/Wave"])
    }

    @Test
    fun LayerGraph_RenameDefaultDeleteAndDrag_StayInTheLayer() {
        val w = opened()
        w.showGraph("Aim")
        assertTrue(w.renameState("Aiming", "Aim Pose"))
        assertEquals("Aim Pose", layer(w).transitions.single().to, "transitions follow the rename")
        assertTrue(w.setDefault("Aim Pose"))
        assertEquals("Aim Pose", layer(w).defaultState)
        assertEquals("idle", w.fullAsset.orFail().defaultState)

        w.beginDrag("Off")
        val start = w.positions().getValue("Off")
        w.dragTo(50f, 10f)
        w.endDrag()
        assertEquals(NodePos(start.x + 50f, start.y + 10f), w.fullAsset.orFail().layout["@Aim/Off"])
        assertEquals(NodePos(start.x + 50f, start.y + 10f), w.positions()["Off"])
        assertEquals(NodePos(0f, 0f), w.fullAsset.orFail().layout["idle"], "the base boxes do not move")

        w.select("Off")
        assertTrue(w.deleteSelection())
        assertEquals(listOf("Aim Pose"), layer(w).states.map { it.name })
        assertTrue(w.fullAsset.orFail().layout.keys.none { it == "@Aim/Off" })
        repeat(4) { undo.undo() }
        assertEquals(aim, layer(w))
    }

    @Test
    fun RequestTransitionsInALayer_DeclareTheirParameterOnTheController() {
        val w = opened()
        w.showGraph("Aim")
        assertNotNull(w.transitions.addRequest(ANY_STATE_NODE, "Aiming"))
        assertEquals(TransitionDef(null, "Aiming", listOf(TransitionCondition("Aiming", ConditionOp.TRUE))), layer(w).transitions.last())
        assertTrue(w.fullAsset.orFail().parameters.any { it.name == "Aiming" && it.type == ParameterType.BOOL })
        undo.undo()
        assertEquals(asset, w.fullAsset)
    }

    @Test
    fun ParametersStayControllerWide_AndARenameReachesTheLayer() {
        val w = opened()
        w.showGraph("Aim")
        assertEquals(listOf("speed", "aiming"), w.parameters().map { it.name }, "the whole controller's parameters")
        assertTrue(w.parameterEdits.rename("aiming", "isAiming"))
        assertEquals("isAiming", layer(w).transitions.single().conditions.single().parameter)
        assertEquals(
            "isAiming",
            w.asset.orFail().transitions.single().conditions.single().parameter,
            "the shown graph too",
        )
    }

    @Test
    fun SwitchingGraphs_ClearsTheSelection_AndCopyPasteGoesFromBaseToLayer() {
        val w = opened()
        w.selectNodes(setOf("idle", "run"))
        assertTrue(w.copySelection())
        w.showGraph("Aim")
        assertTrue(w.selectedNodes.isEmpty())
        assertTrue(w.paste())
        assertEquals(listOf("Off", "Aiming", "idle", "run"), layer(w).states.map { it.name })
        assertEquals("run", layer(w).transitions.last().to, "the copied transition came along")
        assertEquals(asset.states, w.fullAsset.orFail().states)

        w.showGraph(null)
        assertNull(w.graph)
        assertEquals(asset.states, w.asset.orFail().states)
        w.showGraph("Missing")
        assertNull(w.graph, "an unknown layer shows the base states")
    }

    @Test
    fun RenamingOrRemovingTheShownLayer_FollowsIt() {
        val w = opened()
        w.showGraph("Aim")
        w.addState(NodePos(10f, 20f), "Wave")
        assertTrue(w.layers.rename("Aim", "Aiming Layer"))
        assertEquals("Aiming Layer", w.graph, "the graph follows the rename")
        assertEquals(NodePos(10f, 20f), w.fullAsset.orFail().layout["@Aiming Layer/Wave"], "and so do the boxes")
        assertNull(w.fullAsset.orFail().layout["@Aim/Wave"])

        assertTrue(w.layers.remove("Aiming Layer"))
        assertNull(w.graph)
        assertTrue(w.fullAsset.orFail().layout.keys.none { it.startsWith("@") }, "its boxes went with it")
        assertEquals(asset.states, w.asset.orFail().states)
    }

    @Test
    fun View_AndMerge_RoundTrip() {
        val view = LayerGraphs.view(asset.copy(layout = asset.layout + ("@Aim/Off" to NodePos(5f, 6f))), "Aim")
        assertEquals(mapOf("Off" to NodePos(5f, 6f)), view.layout)
        assertTrue(view.layers.isEmpty() && view.tilts.isEmpty())
        assertEquals(asset.parameters, view.parameters)
        val full = asset.copy(layout = asset.layout + ("@Aim/Off" to NodePos(5f, 6f)))
        assertEquals(full, LayerGraphs.merge(full, "Aim", view), "an unchanged view gives the controller back")
        assertEquals(asset, LayerGraphs.view(asset, null))
        assertEquals(asset, LayerGraphs.view(asset, "Missing"))
    }
}
