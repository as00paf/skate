package com.pafoid.skate.editor.operations

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/**
 * Finds operations by words, so an agent asks instead of reading the whole list: `skate ops --grep` and the MCP tool
 * `operations_search` (docs/design/CLI-5.md). Every word must appear, case-insensitive, in the id, the description or
 * an option's name or doc; matches in the id rank first.
 */
object OperationSearch {
    fun words(query: String): List<String> = query.split(Regex("\\s+")).map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    fun search(query: String, area: String? = null, ops: List<Operation<*>> = EditorOperations.all): List<Operation<*>> {
        val words = words(query)
        if (words.isEmpty()) return emptyList()
        return ops.asSequence()
            .filter { area == null || it.area == area }
            .mapNotNull { op ->
                val id = op.id.lowercase()
                val text = (listOf(op.description) + op.params.flatMap { listOf(it.name, it.doc) }).joinToString("\n").lowercase()
                if (words.all { it in id || it in text }) op to words.count { it in id } else null
            }
            .sortedByDescending { it.second }
            .map { it.first }
            .toList()
    }

    data class Query(val query: String, val area: String?)

    val searchOp = object : Operation<Query>(
        "operations.search", "Finds operations whose id, description or options contain every word of the query", OpKind.QUERY,
        listOf(
            OpParam("query", OpParamType.STRING, required = true, doc = "Words to find, such as 'rigid body' or 'export android'"),
            OpParam("area", OpParamType.STRING, required = false, doc = "Only this area (the id's first part, such as entity)"),
        ),
    ) {
        override fun parse(args: OpArgs): Query {
            val query = args.string("query")
            if (words(query).isEmpty()) throw OpFailure("'query' needs at least one word")
            return Query(query, args.optString("area"))
        }

        override fun run(session: EditorSession, args: Query) = OpResult.Ok(buildJsonObject {
            putJsonArray("operations") {
                search(args.query, args.area).forEach { op ->
                    add(buildJsonObject {
                        put("id", op.id)
                        put("tool", op.toolName)
                        put("kind", OperationDocs.kind(op.kind))
                        if (op.needsDisplay) put("needsDisplay", true)
                        put("description", op.description)
                        putJsonArray("options") {
                            op.params.forEach { p ->
                                add(buildJsonObject {
                                    put("name", p.name)
                                    put("type", p.type.name.lowercase())
                                    put("required", p.required)
                                    put("doc", p.doc)
                                })
                            }
                        }
                    })
                }
            }
        })
    }

    val all: List<Operation<*>> = listOf(searchOp)
}
