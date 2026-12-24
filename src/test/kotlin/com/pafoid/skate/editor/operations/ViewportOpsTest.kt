package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.settings.AspectPreset
import com.pafoid.skate.editor.settings.MemoryViewportAspectStore
import com.pafoid.skate.editor.settings.ViewportAspect
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ViewportOpsTest {
    private val store = MemoryViewportAspectStore()
    private val session = run {
        val logger = LoggerService()
        mockEditorSession(UndoRedoManager(EventSystem(), logger), logger).let {
            EditorSession(it.engine, it.projects, it.undoRedo, viewport = store)
        }
    }

    private fun set(args: JsonObject): OpResult = ViewportOps.setAspectPreview.invoke(session, args)

    private fun ok(args: JsonObject): JsonObject {
        val result = set(args)
        assertTrue(result is OpResult.Ok, "$result")
        return (result as OpResult.Ok).data.jsonObject
    }

    @Test
    fun SetAspectPreview_IsListedForTheCliAndMcp() {
        assertTrue(EditorOperations.find("viewport.setAspectPreview") === ViewportOps.setAspectPreview)
        assertEquals("viewport_setAspectPreview", ViewportOps.setAspectPreview.toolName)
    }

    @Test
    fun SetAspectPreview_WritesTheStore_TheEditorsSettingsInTheEditor() {
        val data = ok(buildJsonObject { put("aspect", "9:19.5"); put("safeArea", true) })
        assertEquals(ViewportAspect(AspectPreset.PHONE_9_19_5, simulateSafeArea = true), store.viewportAspect)
        assertEquals("9:19.5", data.getValue("aspect").jsonPrimitive.content)
        assertEquals(9f / 19.5f, data.getValue("ratio").jsonPrimitive.float, 1e-6f)
        assertTrue(data.getValue("safeArea").jsonPrimitive.boolean)
    }

    @Test
    fun SetAspectPreview_KeepsWhatItIsNotGiven() {
        ok(buildJsonObject { put("aspect", "32:9"); put("safeArea", true) })
        ok(buildJsonObject { put("safeArea", false) })
        assertEquals(ViewportAspect(AspectPreset.SUPERWIDE_32_9, simulateSafeArea = false), store.viewportAspect)
        ok(buildJsonObject { put("aspect", "16:10") })
        assertEquals(ViewportAspect(AspectPreset.WIDE_16_10, simulateSafeArea = false), store.viewportAspect)
    }

    @Test
    fun SetAspectPreview_Project_FollowsTheProjectAgain() {
        ok(buildJsonObject { put("aspect", "4:3") })
        val data = ok(buildJsonObject { put("aspect", "Project") })
        assertEquals(null, store.viewportAspect.preset)
        assertEquals("project", data.getValue("aspect").jsonPrimitive.content)
    }

    @Test
    fun SetAspectPreview_UnknownRatio_FailsAndChangesNothing() {
        ok(buildJsonObject { put("aspect", "21:9") })
        val failed = set(buildJsonObject { put("aspect", "5:4") })
        assertTrue(failed is OpResult.Failed && "9:19.5" in failed.message, "$failed")
        assertEquals(AspectPreset.ULTRAWIDE_21_9, store.viewportAspect.preset)
    }
}
