package com.pafoid.skate.mcp

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.templates.TemplateRegistry
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.File

/** The sample [id] made in [dir] by `project.create`, as `skate sample` does; its project file. */
internal fun createSample(id: String, dir: File): File {
    val session = emptyHeadlessEditorSession { _, _ -> }
    try {
        val args = buildJsonObject {
            put("name", TemplateRegistry.sampleNames.getValue(id))
            put("folder", dir.absolutePath)
            put("template", id)
            put("copyEngineDefaults", false)
        }
        return when (val r = ProjectLifecycleOps.create.invoke(session, args)) {
            is OpResult.Ok -> File(r.data.jsonObject.getValue("projectFile").jsonPrimitive.content)
            is OpResult.Failed -> error(r.message)
        }
    } finally {
        session.close()
    }
}
