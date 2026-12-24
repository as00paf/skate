package com.pafoid.skate.editor.capture

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.render.rhi.RhiContext
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.testing.GpuTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.io.path.createTempDirectory

@GpuTest
class CaptureThenHeadlessGpuTest {
    @Test
    fun CaptureThenHeadlessScenario_InOneSession_AndEveryShowcaseScenarioPasses() {
        val dir = createTempDirectory("skate-cli29").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            ok(ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "Cli29")
                put("folder", dir.path)
                put("template", FeatureShowcaseTemplate.ID)
                put("copyEngineDefaults", false)
            }))
            val pair = ok(ScenarioOps.run.invoke(session, buildJsonObject {
                put("scenarios", "Scenarios/shots/overview.scenario.json,Scenarios/areas/destruction.scenario.json")
            }))
            assertNull(RhiContext.device, "the render host's device stays on its render thread")
            assertEquals(0, count(pair, "failed"), "${pair.data}")
            assertEquals(2, count(pair, "passed"), "${pair.data}")

            val all = ok(ScenarioOps.run.invoke(session, buildJsonObject {}))
            assertEquals(0, count(all, "failed"), "${all.data}")
            assertTrue(count(all, "passed") > 2, "${all.data}")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun count(result: OpResult.Ok, key: String): Int = result.data.jsonObject.getValue(key).jsonPrimitive.int

    private fun ok(result: OpResult): OpResult.Ok {
        assertTrue(result is OpResult.Ok, "$result")
        return result as OpResult.Ok
    }
}
