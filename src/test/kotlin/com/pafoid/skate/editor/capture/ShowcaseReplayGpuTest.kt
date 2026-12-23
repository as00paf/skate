package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ReplayOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.testing.GpuTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.io.path.createTempDirectory

@GpuTest
class ShowcaseReplayGpuTest {
    @Test
    fun Showcase_AFourSecondBufferKeepsTheWholeRange() {
        val dir = createTempDirectory("skate-ani81").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(
                session,
                buildJsonObject {
                    put("name", "Ani81")
                    put("folder", dir.path)
                    put("template", FeatureShowcaseTemplate.ID)
                    put("copyEngineDefaults", false)
                },
            )
            assertTrue(created is OpResult.Ok, "$created")
            val exported = ReplayOps.export.invoke(
                session,
                buildJsonObject {
                    put("from", 3f)
                    put("to", 6f)
                    put("width", 320)
                    put("height", 180)
                    put("sound", false)
                    put("out", "Videos/take.avi")
                },
            )
            assertTrue(exported is OpResult.Ok, "$exported")
            val data = (exported as OpResult.Ok).data.jsonObject
            val short = data.getValue("warnings").jsonArray.map { it.jsonPrimitive.content }
                .filter { "holds only" in it }
            assertTrue(short.isEmpty(), "$short")
            assertEquals(90, data.getValue("frames").jsonPrimitive.content.toInt())
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }
}
