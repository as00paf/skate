package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.assetimport.osm.CityGenerator
import com.pafoid.skate.editor.assetimport.osm.CityOptions
import com.pafoid.skate.editor.assetimport.osm.CityRequest
import com.pafoid.skate.editor.assetimport.osm.OsmDataTest
import com.pafoid.skate.editor.events.CityImportAction
import com.pafoid.skate.editor.systems.AssetFolders
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.CityImportActionHandler
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.systems.GameObjectManager
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * EDT-153 (AST-17 §8): a generated city's saved data, `Assets/Data/<city>.osm.json`, is its Asset Browser entry. It is
 * badged when built for another physics backend, regenerates from its menu through the handler, and the Models tab's
 * empty space opens the City dialog.
 */
class CityEntriesTest {
    @TempDir
    lateinit var dir: File

    private val projectDir get() = File(dir, "Game").also { if (!it.isDirectory) ProjectLayout.create(it) }
    private val serializer get() = Serializer(AssetPaths().apply { projectRoot = projectDir.absoluteFile })
    private fun generator() = CityGenerator(projectDir, serializer)

    /** A city generated for [backend] with roads off; its snapshot file. */
    private fun city(backend: PhysicsBackend = PhysicsBackend.BULLET): File =
        generator().generate(CityRequest(OsmDataTest.BOX, "Test Square", CityOptions(roads = false)), OsmDataTest.fixture(), backend).snapshotFile

    @Test
    fun theSnapshot_IsListedInTheDataTab_WithItsAreaNameAndBackend() {
        val snapshot = city()
        assertEquals(AssetFolder.DATA, AssetFolders.folderFor(snapshot))
        assertTrue(CityGenerator.isSnapshot(snapshot))
        assertFalse(CityGenerator.isSnapshot(File(snapshot.parentFile, "other.json").apply { writeText("{}") }))
        assertEquals(PhysicsBackend.BULLET, CityGenerator.builtFor(snapshot))
        val (box, name) = CityGenerator.savedArea(snapshot)!!
        assertEquals(CityGenerator.boxText(OsmDataTest.BOX), CityGenerator.boxText(box))
        assertEquals("Test Square", name)

        val entries = CityEntries { PhysicsBackend.BULLET }
        assertTrue(entries.isCity(snapshot))
        assertEquals(snapshot.name.removeSuffix(".osm.json"), entries.cityName(snapshot))
        assertTrue(snapshot.name.lowercase().startsWith("test"), snapshot.name)
        assertFalse(entries.isCity(File(projectDir, "Assets/Data/table.json")))
    }

    @Test
    fun outdated_WhenTheBackendNeedsOtherColliders_CachedUntilTheSidecarChanges() {
        val snapshot = city(PhysicsBackend.BULLET)
        var backend: PhysicsBackend? = PhysicsBackend.BULLET
        val entries = CityEntries { backend }
        assertFalse(entries.isOutdated(snapshot))
        backend = PhysicsBackend.JOLT
        assertFalse(entries.isOutdated(snapshot), "mesh colliders on Bullet and Jolt alike")
        backend = PhysicsBackend.SIMPLE
        assertTrue(entries.isOutdated(snapshot), "Simple needs box colliders")
        assertTrue(CityGenerator.isOutdated(snapshot, PhysicsBackend.SIMPLE))
        backend = null
        assertFalse(entries.isOutdated(snapshot), "no project, no badge")

        // Rebuilt for Simple behind the cache's back but with the old timestamp: the cached answer stands
        backend = PhysicsBackend.SIMPLE
        val sidecar = AssetMeta.sidecarOf(snapshot)
        val stamp = sidecar.lastModified()
        val meta = AssetMeta.read(snapshot)!!
        AssetMeta.write(snapshot, meta.copy(settings = meta.settings + (CityGenerator.META_BACKEND to PhysicsBackend.SIMPLE.name)))
        sidecar.setLastModified(stamp)
        assertTrue(entries.isOutdated(snapshot), "read once per sidecar change, not every frame")
        sidecar.setLastModified(stamp + 2000)
        assertFalse(entries.isOutdated(snapshot))
    }

    @Test
    fun aCityNeverBuilt_OrWithoutItsArea_IsNotOutdated_AndCannotOpen() {
        val bare = File(projectDir, "Assets/Data/lost.osm.json").apply { parentFile.mkdirs(); writeText(OsmDataTest.fixture()) }
        assertNull(CityGenerator.builtFor(bare))
        assertFalse(CityGenerator.isOutdated(bare, PhysicsBackend.SIMPLE))
        assertNull(CityGenerator.savedArea(bare))
        assertTrue(generator().outdatedCities(PhysicsBackend.SIMPLE).isEmpty())
    }

    @Test
    fun regenerateFromTheMenu_RebuildsForTheProjectBackend_WithTheLastOptions() {
        val snapshot = city(PhysicsBackend.BULLET)
        val events = EventSystem()
        val logger = LoggerService().apply { consoleSink = { _, _ -> } }
        val scene = Scene("Main")
        val manager = GameObjectManager().also { it.init(scene) }
        val registered = ArrayList<File>()
        val reports = ArrayList<Pair<String, Boolean>>()
        var hasProject = true
        CityImportActionHandler(
            events, UndoRedoManager(events, logger), serializer, manager, { scene }, { registered += it }, {},
            generator = { if (hasProject) generator() else null },
            backend = { PhysicsBackend.SIMPLE },
            report = { key, _, error -> reports += key to error },
        )
        assertTrue(CityEntries { PhysicsBackend.SIMPLE }.isOutdated(snapshot))

        events.publish(CityImportAction.Regenerate(snapshot))
        assertEquals(listOf("city.msg.regenerated" to false), reports)
        assertEquals(PhysicsBackend.SIMPLE, CityGenerator.builtFor(snapshot))
        assertFalse(CityEntries { PhysicsBackend.SIMPLE }.isOutdated(snapshot))
        assertFalse(generator().lastOptions(snapshot)!!.roads, "kept the options it was built with")
        assertTrue(registered.isNotEmpty(), "the rebuilt files are registered")
        assertTrue(scene.children.isEmpty(), "nothing added to the scene: scenes using it follow the prefab")

        reports.clear()
        events.publish(CityImportAction.Regenerate(File(snapshot.parentFile, "gone.osm.json")))
        assertEquals(listOf("city.msg.generate_failed" to true), reports)
        reports.clear()
        hasProject = false
        events.publish(CityImportAction.Regenerate(snapshot))
        assertEquals(listOf("city.msg.no_project" to true), reports)
    }

    @Test
    fun theModelsTab_OffersCityFromOsm_WithAProject() {
        assertEquals(
            listOf(EmptySpaceItem.NEW_SHADER, EmptySpaceItem.CITY_FROM_OSM, EmptySpaceItem.REFRESH, EmptySpaceItem.SHOW_FOLDER, EmptySpaceItem.COPY_FOLDER_PATH),
            EmptySpaceItem.assetTab(true, hasProject = true, cityImport = true),
        )
        assertFalse(EmptySpaceItem.CITY_FROM_OSM in EmptySpaceItem.assetTab(true, hasProject = false, cityImport = true))
        assertFalse(EmptySpaceItem.CITY_FROM_OSM in EmptySpaceItem.assetTab(true, hasProject = true))
        assertEquals(EmptySpaceItem.Group.CREATE, EmptySpaceItem.CITY_FROM_OSM.group)
    }

    @Test
    fun stringsExistInEnglishAndFrench() {
        val strings = StringManager(mockk(relaxed = true), "en").apply { loadStrings(Assets.Strings.EDITOR_STRINGS) }
        val keys = listOf(
            "lbl.asset_browser.city.outdated", "lbl.asset_browser.city.outdated.tooltip",
            "context.asset_browser.city.open", "context.asset_browser.city.open.tooltip",
            "context.asset_browser.city.regenerate", "context.asset_browser.city.regenerate.tooltip",
            "city.msg.opened", "city.msg.open_failed", "lbl.city.rebuilds", "lbl.city.new_city",
        )
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
        }
    }
}
