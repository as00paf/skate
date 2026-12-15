package com.pafoid.skate.editor.operations

import io.mockk.mockk
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OperationSearchTest {
    private fun op(id: String, description: String, vararg params: OpParam) = object : Operation<Unit>(id, description, OpKind.QUERY, params.toList()) {
        override fun parse(args: OpArgs) = Unit
        override fun run(session: EditorSession, args: Unit) = OpResult.Ok()
    }

    private val ops = listOf(
        op("physics.setGravity", "Sets the world gravity of a rigid body scene"),
        op("entity.create", "Creates an entity", OpParam("rigidBody", OpParamType.BOOL, required = false, doc = "Adds a body")),
        op("rigid.add", "Adds a body"),
        op("audio.play", "Plays a sound"),
    )

    @Test
    fun Search_NeedsEveryWord_AnywhereAndInAnyCase_IdMatchesFirst() {
        assertEquals(listOf("rigid.add", "physics.setGravity", "entity.create"), OperationSearch.search("RIGID  body", ops = ops).map { it.id })
        assertEquals(listOf("entity.create"), OperationSearch.search("rigid", area = "entity", ops = ops).map { it.id })
        assertEquals(emptyList(), OperationSearch.search("rigid sound", ops = ops))
        assertEquals(emptyList(), OperationSearch.search("   ", ops = ops))
    }

    @Test
    fun SearchOperation_FindsRealOperationsWithTheirToolNames() {
        val result = OperationSearch.searchOp.invoke(mockEditorSession(mockk(relaxed = true)), JsonObject(mapOf("query" to JsonPrimitive("update ai files"))))
        val found = (result as OpResult.Ok).data.jsonObject.getValue("operations").jsonArray.map { it.jsonObject }
        val first = found.first()
        assertEquals("project.updateAiFiles", first.getValue("id").jsonPrimitive.content)
        assertEquals("project_updateAiFiles", first.getValue("tool").jsonPrimitive.content)
        assertEquals("file", first.getValue("kind").jsonPrimitive.content)
        assertEquals("force", first.getValue("options").jsonArray.single().jsonObject.getValue("name").jsonPrimitive.content)
        val blank = OperationSearch.searchOp.invoke(mockEditorSession(mockk(relaxed = true)), JsonObject(mapOf("query" to JsonPrimitive(" "))))
        assertTrue(blank is OpResult.Failed)
        assertTrue(OperationSearch.searchOp in EditorOperations.all && ProjectAiFilesOps.update in EditorOperations.all)
    }
}
