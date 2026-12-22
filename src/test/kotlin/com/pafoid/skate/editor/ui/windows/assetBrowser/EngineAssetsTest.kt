package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.events.FileSystemEvent
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.utils.Hashing
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class EngineAssetsTest {
    @TempDir
    lateinit var dir: File

    private val project by lazy { File(dir, "Game").also { ProjectLayout.create(it) }.absoluteFile }
    private val reference = EngineDefaults.Data.SKATER_CHARACTER
    private val logical = checkNotNull(EngineDefaults.logicalPath(reference))
    private val engineFile by lazy { checkNotNull(EngineDefaultResolver().engineFile(logical)) }

    private val events = EventSystem()
    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val undo = UndoRedoManager(events, logger)
    private val strings = StringManager(mockk(relaxed = true), "en").apply {
        loadStrings(Assets.Strings.EDITOR_STRINGS)
    }
    private val registry by lazy { AssetRegistry(project) }
    private var invalidated = 0
    private var fsChanges = 0
    private var hasProject = true
    private val printed get() = logger.logs.map { it.message to it.level }

    private val engine = mockk<Engine>(relaxed = true) {
        every { eventSystem } returns events
        every { logger } returns this@EngineAssetsTest.logger
        every { stringManager } returns strings
    }

    private fun handler() = EngineAssets(
        EditorSession(engine, mockk(relaxed = true), undo),
        projectDir = { project.takeIf { hasProject } },
        files = EngineAssetFiles(
            register = { registry.register(it) },
            delete = { registry.delete(it) },
            invalidate = { invalidated++ },
        ),
    ).also { events.subscribe<FileSystemEvent.FileSystemChangedEvent> { fsChanges++ } }

    private fun override(): File? = EngineDefaultResolver { project }.overrideFile(logical)

    private fun copyState() = EngineAssetCopier().copyStatuses(project).single { it.reference == reference }.state

    @Test
    fun copyIntoProject_MakesTheOverride_AndIsUndoable() {
        val handler = handler()
        assertNull(override())
        handler.copyIntoProject(reference)

        val copy = File(ProjectLayout.assetsDir(project), logical)
        assertTrue(copy.isFile, "$printed")
        assertArrayEquals(engineFile.readBytes(), copy.readBytes())
        val meta = checkNotNull(AssetMeta.read(copy))
        assertEquals(logical, meta.settings[EngineDefaults.META_SOURCE])
        assertEquals(copy.canonicalFile, override()?.canonicalFile, "engine:$logical now resolves to the copy")
        assertTrue(printed.any { it.first == "Copied ${copy.name} into the project as Assets/$logical." }, "$printed")
        assertTrue(invalidated > 0 && fsChanges > 0, "engine: resolution and the Asset Browser refreshed")

        assertEquals(1, undo.getUndoCount())
        undo.undo()
        assertFalse(copy.exists())
        assertFalse(AssetMeta.sidecarOf(copy).exists())
        assertNull(override(), "back to the engine's file")
        undo.redo()
        assertTrue(copy.isFile)
        assertEquals(meta.guid, AssetMeta.read(copy)?.guid, "redo puts back the same copy")
    }

    @Test
    fun copyingTwice_OrWithoutAProject_IsReported_AndChangesNothing() {
        val handler = handler()
        assertNotNull(handler.copyIntoProject(reference))
        assertNull(handler.copyIntoProject(reference))
        val copyFailed = printed.any { (message, level) ->
            level == LogLevel.ERROR && message.startsWith("Could not copy skater.character.json")
        }
        assertTrue(copyFailed, "$printed")
        assertEquals(1, undo.getUndoCount())
        hasProject = false
        assertNull(handler.copyIntoProject(reference))
        assertEquals("Open a project first to copy skater.character.json into it.", printed.last().first)
    }

    @Test
    fun replaceWithEngine_DropsEdits_AndUndoBringsThemBack() {
        val handler = handler()
        val copy = checkNotNull(handler.copyIntoProject(reference))
        copy.writeText("{ \"my\": \"edits\" }")
        val editedMeta = AssetMeta.sidecarOf(copy).readText()
        assertEquals(EngineAssetCopier.CopyState.MODIFIED, copyState())

        handler.replace(listOf(copy))
        assertArrayEquals(engineFile.readBytes(), copy.readBytes())
        assertEquals(EngineAssetCopier.CopyState.UNCHANGED, copyState())
        assertEquals("Replaced ${copy.name} with the engine version.", printed.last().first)

        undo.undo()
        assertEquals("{ \"my\": \"edits\" }", copy.readText())
        assertEquals(editedMeta, AssetMeta.sidecarOf(copy).readText())
        undo.redo()
        assertArrayEquals(engineFile.readBytes(), copy.readBytes())
    }

    private fun outdatedCopy(handler: EngineAssets): File {
        val copy = checkNotNull(handler.copyIntoProject(reference))
        copy.writeText("{ \"older\": \"engine version\" }")
        val meta = checkNotNull(AssetMeta.read(copy))
        val olderSha = EngineDefaults.META_SHA256 to Hashing.sha256(copy)
        AssetMeta.write(copy, meta.copy(settings = meta.settings + olderSha))
        return copy
    }

    @Test
    fun newerEngineVersions_AreAnnouncedOnOpen_ListedByTheBanner_AndUpdatedInOneStep() {
        val handler = handler()
        val copy = outdatedCopy(handler)
        assertEquals(listOf(copy), EngineAssets.updatable(EngineAssetCopier(), project))
        handler.checkUpdates()
        assertEquals(UPDATES_NOTE, printed.last().first)

        val entries = AssetBrowserListing().build(project).values.flatten()
        val entry = entries.single { it.file.canonicalFile == copy.canonicalFile }
        assertEquals(listOf(EngineBadge.ENGINE_COPY, EngineBadge.UPDATE_AVAILABLE), entry.badges)
        assertEquals(EngineCopyMenu.Offer.REPLACE, EngineCopyMenu.offer(entry))
        assertEquals(listOf(entry.file), EngineCopyMenu.updatable(entries))

        val before = undo.getUndoCount()
        handler.replace(EngineCopyMenu.updatable(entries))
        assertEquals(before + 1, undo.getUndoCount())
        assertTrue(EngineAssets.updatable(EngineAssetCopier(), project).isEmpty())
        val count = logger.logs.size
        handler.checkUpdates()
        assertEquals(count, logger.logs.size, "nothing to announce any more")
        undo.undo()
        assertEquals("{ \"older\": \"engine version\" }", copy.readText())
    }

    @Test
    fun aStartedService_ChecksUpdatesWhenAProjectOpens_UntilClosed() {
        val service = handler()
        outdatedCopy(service)
        service.start()
        assertSame(service, EngineAssets.active)
        events.publish(ProjectEvent.Opened(mockk(relaxed = true)))
        assertEquals(UPDATES_NOTE, printed.last().first)

        service.close()
        assertNull(EngineAssets.active)
        val count = logger.logs.size
        events.publish(ProjectEvent.Opened(mockk(relaxed = true)))
        assertEquals(count, logger.logs.size)
    }

    @Test
    fun theMenuAndBanner_FollowTheBadges() {
        val file = File(project, "Assets/Textures/metal.png")
        fun entry(vararg badges: EngineBadge, folder: AssetFolder = AssetFolder.TEXTURES) =
            BrowserEntry(file, folder, badges.toList(), "engine:Textures/metal.png")
        assertEquals(EngineCopyMenu.Offer.COPY, EngineCopyMenu.offer(entry(EngineBadge.ENGINE)))
        val engineCopy = EngineBadge.ENGINE_COPY
        val update = EngineBadge.UPDATE_AVAILABLE
        val unchanged = EngineCopyMenu.offer(entry(engineCopy))
        assertEquals(EngineCopyMenu.Offer.NONE, unchanged, "unchanged copy: nothing to replace")
        assertEquals(EngineCopyMenu.Offer.REPLACE, EngineCopyMenu.offer(entry(engineCopy, EngineBadge.MODIFIED)))
        val own = BrowserEntry(file, AssetFolder.TEXTURES)
        assertEquals(EngineCopyMenu.Offer.NONE, EngineCopyMenu.offer(own), "the project's own file")

        assertEquals(listOf(file), EngineCopyMenu.updatable(listOf(entry(engineCopy, update))))
        val edited = entry(engineCopy, EngineBadge.MODIFIED, update)
        assertTrue(EngineCopyMenu.updatable(listOf(edited)).isEmpty(), "edited copies are never updated in bulk")
        val shader = entry(engineCopy, update, folder = AssetFolder.SHADERS)
        assertTrue(EngineCopyMenu.updatable(listOf(shader)).isEmpty(), "shaders follow the engine")
    }

    @Test
    fun stringsExistInEnglishAndFrench() {
        val keys = listOf(
            "context.asset_browser.copy_into_project", "context.asset_browser.copy_into_project.tooltip",
            "context.asset_browser.replace_with_engine", "context.asset_browser.replace_with_engine.tooltip",
            "context.asset_browser.replace_with_engine.modified_tooltip", "lbl.asset_browser.engine_updates",
            "lbl.asset_browser.engine_updates.tooltip", "btn.asset_browser.update_engine_defaults",
            "btn.asset_browser.update_engine_defaults.tooltip", "btn.asset_browser.dismiss_engine_updates",
            "btn.asset_browser.dismiss_engine_updates.tooltip", "msg.engine_asset.no_project",
            "msg.engine_asset.copy_failed", "msg.engine_asset.copied", "msg.engine_asset.replace_failed",
            "msg.engine_asset.replaced", "msg.engine_asset.updated", "msg.engine_asset.updates_available",
            "command.CopyEngineAssetCommand", "command.ReplaceWithEngineVersionCommand",
        )
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            keys.forEach { assertFalse(strings.getString(it).startsWith("!!"), "$locale $it") }
        }
    }

    private companion object {
        const val UPDATES_NOTE = "1 engine default(s) have newer versions: Update them from the Asset Browser."
    }
}
