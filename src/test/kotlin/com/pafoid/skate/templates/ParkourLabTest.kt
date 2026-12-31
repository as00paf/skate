package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenarioFiles
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class ParkourLabTest {
    @Test
    fun `every row's scenario passes in a new project`() {
        val dir = createTempDirectory("skate-parkour-lab").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "ParkourLab")
                put("folder", dir.path)
                put("template", ParkourTemplate.ID)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            val scenarios = dir.walkTopDown().map(File::getPath)
                .filter { it.endsWith(ScenarioFiles.EXTENSION) }.toList()
            assertTrue(scenarios.size == ParkourLab.ROWS.size, "$scenarios")
            val result = ScenarioOps.run.invoke(session, buildJsonObject {
                put("scenarios", scenarios.joinToString(","))
            })
            assertTrue(result is OpResult.Ok && !result.hasErrors, "$result")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }
}
