package com.pafoid.skate.editor.ui.windows.osm

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.CityResult
import com.pafoid.skate.editor.assetimport.osm.GeoBox
import com.pafoid.skate.editor.assetimport.osm.GeoPoint
import com.pafoid.skate.editor.assetimport.osm.OsmDataTest
import com.pafoid.skate.editor.assetimport.osm.OsmSamples
import com.pafoid.skate.engine.assets.attribution.AttributionLedger
import com.pafoid.skate.editor.assetstore.StoreCancelledException
import com.pafoid.skate.editor.assetstore.StoreHttpException
import com.pafoid.skate.editor.events.CityImportAction
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.CityImportActionHandler
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.prefab.PrefabInstance
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-71: the city dialog's logic. An area is picked on the map, fetched (fake Overpass), generated into a real
 * project folder, and added to the scene as one undoable step.
 */
class CityImportModelTest {
    @TempDir
    lateinit var dir: File

    private val w = 800.0
    private val h = 500.0
    private val projectDir get() = File(dir, "Game").also { if (!it.isDirectory) ProjectLayout.create(it) }
    private val serializer get() = Serializer(AssetPaths().apply { projectRoot = projectDir.absoluteFile })

    private var snapshot: () -> String = { OsmDataTest.fixture() }
    private val fetched = ArrayList<GeoBox>()
    private val generated = ArrayList<CityResult>()
    private var backend = PhysicsBackend.BULLET
    private var hasProject = true

    private fun model() = CityImportModel(
        fetchSnapshot = { box, _ -> fetched += box; snapshot() },
        searchPlaces = { _, _ -> listOf(PlaceHit("Place de la Bastille, Paris", GeoPoint(48.853, 2.369), null)) },
        canSearch = { true },
        generator = { if (hasProject) CityGenerator(projectDir, serializer) else null },
        backend = { backend },
        readSample = { s -> EngineDefaultResolver().resolve(s.reference)?.readText() },
        io = { it() },
        main = { it() },
        onGenerated = { generated += it },
    )

    @Test
    fun anAreaPickedOnTheMap_IsFetched_Generated_AndAddedToTheSceneWithUndo() {
        val m = model()
        // Go to the fixture's area and draw its box on the map, corner to corner
        assertTrue(m.go("${OsmDataTest.BOX.center.lat}, ${OsmDataTest.BOX.center.lon}", w, h))
        m.selection.set(null)
        val (x0, y0) = m.view.screenOf(GeoPoint(OsmDataTest.BOX.north, OsmDataTest.BOX.west), w, h)
        val (x1, y1) = m.view.screenOf(GeoPoint(OsmDataTest.BOX.south, OsmDataTest.BOX.east), w, h)
        assertTrue(m.selection.begin(m.view, w, h, x0, y0, drawing = true))
        m.selection.drag(m.view, w, h, x1, y1)
        m.selection.end()
        m.selectionChanged()
        val picked = m.selection.box!!
        assertTrue(picked.areaKm2 in 0.001..GeoBox.MAX_AREA_KM2)

        assertFalse(m.canGenerate(), "fetch first")
        assertTrue(m.canFetch())
        m.fetch()
        assertEquals(listOf(picked), fetched)
        assertEquals(CityImportModel.State.FETCHED, m.state)
        val stats = m.stats!!
        assertTrue(stats.buildings > 0 && stats.chunks > 0, "$stats")
        assertEquals("city.msg.fetched", m.message!!.key)
        assertNotNull(m.overlay)
        assertTrue(m.canGenerate())

        m.name = "Test Square"
        m.generate()
        val result = generated.single()
        assertTrue(result.prefabFile.isFile)
        assertTrue(result.snapshotFile.isFile)
        assertEquals(CityGenerator.PROVIDER, AttributionLedger.load(projectDir).entries.single().provider)
        assertEquals("city.msg.generated", m.message!!.key)

        // The handler adds it to the scene: one undo step
        val events = EventSystem()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val undo = UndoRedoManager(events, logger)
        val scene = Scene("Main")
        val manager = GameObjectManager().also { it.init(scene) }
        val registered = ArrayList<File>()
        CityImportActionHandler(events, undo, serializer, manager, { scene }, { registered += it }, {})
        events.publish(CityImportAction.AddToScene(result))
        val city = scene.children.single()
        assertEquals(result.prefab.id, city.getComponent<PrefabInstance>()!!.prefabId)
        assertEquals(result.files.toSet(), registered.toSet())
        assertTrue(scene.selectedGameObject === city)
        undo.undo()
        assertTrue(scene.children.isEmpty())
        undo.redo()
        assertTrue(scene.children.single() === city)
    }

    @Test
    fun movingTheArea_AfterFetch_AsksToFetchAgain() {
        val m = model()
        m.go("${OsmDataTest.BOX.center.lat}, ${OsmDataTest.BOX.center.lon}", w, h)
        m.fetch()
        assertTrue(m.canGenerate())
        m.preset(250.0, w, h)
        assertFalse(m.fetchMatchesSelection)
        assertFalse(m.canGenerate())
        assertEquals(CityImportModel.State.IDLE, m.state)
        assertEquals("city.msg.refetch", m.message!!.key)
    }

    @Test
    fun go_ReadsLinksAndCoordinates_AndRejectsText() {
        val m = model()
        assertTrue(m.go("https://www.openstreetmap.org/#map=17/48.8566/2.3522", w, h))
        assertEquals(17.0, m.view.zoom)
        assertEquals(48.8566, m.view.center.lat, 1e-9)
        val box = m.selection.box!!
        assertEquals(CityImportModel.DEFAULT_SIDE, box.sizeMetres.first, 1.0)
        assertFalse(m.go("somewhere nice", w, h))
        assertEquals("city.msg.where_invalid", m.message!!.key)
        assertTrue(m.message!!.error)
    }

    @Test
    fun presets_PutASquareAroundTheMapCentre() {
        val m = model()
        m.view.centerOn(GeoPoint(41.38, 2.16))
        for (side in CityImportModel.PRESETS) {
            m.preset(side, w, h)
            val (bw, bh) = m.selection.box!!.sizeMetres
            assertEquals(side, bw, side * 0.01); assertEquals(side, bh, side * 0.01)
            assertEquals(41.38, m.selection.box!!.center.lat, 1e-6)
        }
    }

    @Test
    fun aSearchHit_PicksItsArea_AndNamesTheCity() {
        val m = model()
        m.search("bastille")
        assertEquals(1, m.places.size)
        m.pick(m.places.single(), w, h)
        assertEquals("Place de la Bastille", m.name)
        assertEquals(CityImportModel.DEFAULT_SIDE, m.selection.box!!.sizeMetres.first, 1.0, "a point gets a 500 m area")
        assertTrue(m.places.isEmpty())
    }

    @Test
    fun theSample_NeedsNoNetwork_AndGeneratesFromTheBundledSnapshot() {
        val m = model()
        m.useSample(OsmSamples.BARCELONA_MACBA, w, h)
        assertTrue(fetched.isEmpty(), "no fetch")
        assertEquals(OsmSamples.BARCELONA_MACBA.box, m.selection.box)
        assertEquals(CityImportModel.State.FETCHED, m.state)
        assertTrue(m.canGenerate())
        m.generate()
        assertTrue(generated.single().prefabFile.isFile)
    }

    @Test
    fun fetchErrors_AndCancel_AreReported() {
        val m = model()
        m.go("48.85, 2.35", w, h)
        snapshot = { throw StoreHttpException(504, "Overpass: Overpass timed out; try a smaller area") }
        m.fetch()
        assertEquals(CityImportModel.State.IDLE, m.state)
        assertEquals("city.msg.fetch_failed", m.message!!.key)
        assertTrue(m.message!!.error)
        snapshot = { throw StoreCancelledException() }
        m.fetch()
        assertEquals("city.msg.cancelled", m.message!!.key)
        assertNull(m.stats)
    }

    @Test
    fun noProject_CannotGenerate_AndSimpleBackendIsFlagged() {
        hasProject = false
        val m = model()
        m.go("${OsmDataTest.BOX.center.lat}, ${OsmDataTest.BOX.center.lon}", w, h)
        m.fetch()
        assertFalse(m.canGenerate())
        assertFalse(m.usesSimpleBackend)
        backend = PhysicsBackend.SIMPLE
        assertTrue(m.usesSimpleBackend)
    }

    @Test
    fun citiesBuiltForAnotherBackend_AreListed_AndRegenerated() {
        val m = model()
        m.useSample(OsmSamples.BARCELONA_MACBA, w, h)
        m.generate()
        m.refreshOutdated()
        assertTrue(m.outdated.isEmpty())
        backend = PhysicsBackend.SIMPLE
        m.refreshOutdated()
        assertEquals(1, m.outdated.size)
        m.regenerate(m.outdated.single())
        assertEquals("city.msg.regenerated", m.message!!.key)
        assertTrue(m.outdated.isEmpty())
    }

    @Test
    fun openingAGeneratedCity_FillsTheDialogOffline_AndGenerateRebuildsIt() {
        val m = model()
        m.useSample(OsmSamples.BARCELONA_MACBA, w, h)
        m.setOptions(m.options.copy(roads = false))
        m.generate()
        val first = generated.single()
        val snapshotFile = first.snapshotFile

        // Asset Browser › Open in City Dialog (EDT-153): a fresh dialog, no fetch
        val opened = model()
        assertTrue(opened.openSnapshot(snapshotFile, w, h))
        assertTrue(fetched.isEmpty(), "offline")
        assertEquals(OsmSamples.BARCELONA_MACBA.name, opened.name)
        assertEquals(CityGenerator.boxText(OsmSamples.BARCELONA_MACBA.box), CityGenerator.boxText(opened.selection.box!!))
        assertFalse(opened.options.roads, "the options it was last built with")
        assertEquals(CityImportModel.State.FETCHED, opened.state)
        assertEquals("city.msg.opened", opened.message!!.key)
        assertTrue(opened.rebuildsOpened)

        // Generate rebuilds the same city for the current backend: no second city, nothing added to the scene
        backend = PhysicsBackend.SIMPLE
        opened.setOptions(opened.options.copy(roads = true))
        opened.generate()
        assertEquals("city.msg.regenerated", opened.message!!.key)
        assertEquals(1, generated.size, "rebuilt, not added again")
        assertEquals(PhysicsBackend.SIMPLE, CityGenerator.builtFor(snapshotFile))
        assertTrue(CityGenerator(projectDir, serializer).lastOptions(snapshotFile)!!.roads)
        assertEquals(1, projectDir.resolve("Assets/Data").listFiles()!!.count { CityGenerator.isSnapshot(it) })

        // A new name makes a new city
        opened.name = "Another Square"
        assertFalse(opened.rebuildsOpened)
        opened.generate()
        assertEquals(2, generated.size)
        assertEquals("city.msg.generated", opened.message!!.key)
        assertEquals(2, projectDir.resolve("Assets/Data").listFiles()!!.count { CityGenerator.isSnapshot(it) })
    }

    @Test
    fun openingASnapshotWithoutItsArea_IsReported() {
        val m = model()
        val bare = File(projectDir, "Assets/Data/lost.osm.json").apply { parentFile.mkdirs(); writeText(OsmDataTest.fixture()) }
        assertFalse(m.openSnapshot(bare, w, h))
        assertEquals("city.msg.open_failed", m.message!!.key)
        assertTrue(m.message!!.error)
        assertNull(m.opened)
        assertEquals(CityImportModel.State.IDLE, m.state)
    }
}
