package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

abstract class ParkourLabRows(
    private val rows: IntRange, private val backend: PhysicsBackend = PhysicsBackend.BULLET,
    private val endsElsewhere: Set<String> = emptySet(),
) {
    @Test
    fun `every row's scenario passes in a new project`() {
        val dir = createTempDirectory("skate-parkour-lab").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
                put("name", "ParkourLab")
                put("folder", dir.path)
                put("template", ParkourTemplate.ID)
                put("physicsBackend", backend.name)
                put("copyEngineDefaults", false)
            })
            assertTrue(created is OpResult.Ok, "$created")
            val names = ParkourLabScenarios.files().keys.toList().slice(rows.first - 1 until rows.last)
            val scenarios = dir.walkTopDown().filter { it.name in names }.map(File::getPath).toList()
            assertTrue(scenarios.size == rows.count(), "$scenarios")
            val result = ScenarioOps.run.invoke(session, buildJsonObject {
                put("scenarios", scenarios.joinToString(","))
            })
            assertTrue(result is OpResult.Ok, "$result")
            val failed = FAILED.findAll("$result").map { it.groupValues[1] }.toSet()
            assertEquals(endsElsewhere, failed, "$result")
            assertEquals(failed.isNotEmpty(), (result as OpResult.Ok).hasErrors, "$result")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }

    private companion object {
        val FAILED = Regex("""LAB (\d+\.\d+): FAIL""")
    }
}

class ParkourLabRows1To3Test : ParkourLabRows(1..3)

class ParkourLabRows4To6Test : ParkourLabRows(4..6)

class ParkourLabHoldsOnJoltTest : ParkourLabRows(4..6, PhysicsBackend.JOLT, endsElsewhere = setOf("6.16"))

class ParkourLabOverheadOnJoltTest : ParkourLabRows(7..7, PhysicsBackend.JOLT)

class ParkourLabMovingOnJoltTest : ParkourLabRows(12..12, PhysicsBackend.JOLT)

class ParkourLabRows7To9Test : ParkourLabRows(7..9)

class ParkourLabRowsFrom10Test : ParkourLabRows(10..ParkourLab.ROWS.size)
