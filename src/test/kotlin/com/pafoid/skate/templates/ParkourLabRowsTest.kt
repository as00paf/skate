package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenarioOps
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

abstract class ParkourLabRows(
    private val rows: Iterable<Int>, private val backend: PhysicsBackend = PhysicsBackend.BULLET,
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
            val names = ParkourLabScenarios.files().keys.toList().slice(rows.map { it - 1 })
            val scenarios = dir.walkTopDown().filter { it.name in names }.map(File::getPath).toList()
            assertTrue(scenarios.size == rows.count(), "$scenarios")
            val result = ScenarioOps.run.invoke(session, buildJsonObject {
                put("scenarios", scenarios.joinToString(","))
            })
            assertTrue(result is OpResult.Ok, "$result")
            assertFalse((result as OpResult.Ok).hasErrors, "$result")
        } finally {
            session.close()
            runCatching { dir.deleteRecursively() }
        }
    }
}

class ParkourLabRows1To3Test : ParkourLabRows(1..3)

class ParkourLabRows4To6Test : ParkourLabRows(4..6)

class ParkourLabHoldsOnJoltTest : ParkourLabRows(listOf(1, 4, 5, 6, 9), PhysicsBackend.JOLT)

class ParkourLabOverheadOnJoltTest : ParkourLabRows(listOf(7, 8, 11), PhysicsBackend.JOLT)

class ParkourLabMovingOnJoltTest : ParkourLabRows(12..12, PhysicsBackend.JOLT)

class ParkourLabRows7To9Test : ParkourLabRows(7..9)

class ParkourLabRowsFrom10Test : ParkourLabRows(10..ParkourLab.ROWS.size)
