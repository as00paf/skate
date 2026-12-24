package com.pafoid.skate.editor.assetimport.osm

import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.MeshCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.ExportOptions
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.ProjectExporter
import com.pafoid.skate.testing.orFail
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class OsmSampleTest {
    @TempDir
    lateinit var dir: File

    private val projectDir get() = File(dir, "Game").also { if (!it.isDirectory) ProjectLayout.create(it) }
    private val serializer get() = Serializer(AssetPaths().apply { projectRoot = projectDir.absoluteFile })

    private fun GameObject.descendants(): List<GameObject> = children.flatMap { listOf(it) + it.descendants() }

    @Test
    fun BundledSample_IsARealSnapshotOfItsArea() {
        val file = EngineDefaultResolver().resolve(OsmSamples.BARCELONA_MACBA.reference).orFail()
        assertTrue(file.length() < 400_000, "a small tile: ${file.length()} bytes")
        val data = OsmParser.parse(file.readText())
        assertTrue(data.buildings.size > 50, "buildings: ${data.buildings.size}")
        assertTrue(data.roads.size > 20, "roads: ${data.roads.size}")
        assertEquals("2026-12-07T20:45:54Z", data.timestamp)
        val c = OsmSamples.BARCELONA_MACBA.box.center
        assertTrue(data.buildings.any { b -> b.outer.flatten().any { kotlin.math.abs(it.lat - c.lat) < 0.002 && kotlin.math.abs(it.lon - c.lon) < 0.002 } })
    }

    @Test
    fun BundledSample_HasItsOdblNotice() {
        val licence = File(EngineDefaultResolver().engineAssetsDir, "Data/Osm/LICENSE.txt").readText()
        assertTrue(CityGenerator.ATTRIBUTION in licence, licence)
        assertTrue(CityGenerator.ODBL_URL in licence && CityGenerator.OSM_COPYRIGHT_URL in licence)
        assertTrue(EngineDefaultResolver().resolve(OsmSamples.BARCELONA_MACBA.reference).orFail().name in licence)
    }

    @Test
    fun GenerateSample_BuildsTheCityOffline_AndCreditsItInTheExport() {
        val result = CityGenerator(projectDir, serializer).generateSample(OsmSamples.BARCELONA_MACBA, PhysicsBackend.BULLET)
        val tree = result.root.descendants()
        assertTrue(tree.count { it.getComponent<RenderComponent>() != null } > 5, "render parts")
        assertTrue(tree.any { it.getComponent<MeshCollider3D>() != null }, "colliders")
        assertTrue(result.prefabFile.isFile)
        val snapshotMeta = AssetMeta.read(result.snapshotFile).orFail()
        assertEquals("2026-12-07T20:45:54Z", snapshotMeta.settings[CityGenerator.META_RETRIEVED])

        val entry = AttributionLedger.load(projectDir)
            .find(CityGenerator.PROVIDER, result.ledgerEntry.sourceId).orFail()
        assertEquals(CityGenerator.ODBL_SPDX, entry.license.spdx)
        assertEquals("MACBA, Barcelona", entry.title)

        val scene = File(ProjectLayout.scenesDir(projectDir).also { it.mkdirs() }, "Main.scene").also { it.writeText("{}") }
        val projectFile = File(projectDir, "Game.skateproject")
        val project = Project(name = "Game", projectPath = projectFile.absolutePath, defaultScene = scene.absolutePath, scenesPath = listOf(scene.absolutePath))
        projectFile.writeText(Serializer().encodeFile(FileKind.PROJECT, project))
        val builds = File(dir, "out")
        val export = ProjectExporter(mockk(relaxed = true)).export(project, ExportOptions(target = ExportTarget.PACK_ONLY, onlyReferenced = false, outputDir = builds.path))
        assertTrue(export.success, "$export")
        val credits = File(builds, ProjectExporter.CREDITS_FILE).readText()
        assertTrue("Map data © OpenStreetMap contributors, ODbL 1.0" in credits && "MACBA, Barcelona" in credits, credits)
    }
}
