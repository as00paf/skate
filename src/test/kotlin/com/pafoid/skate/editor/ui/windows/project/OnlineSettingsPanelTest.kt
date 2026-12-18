package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.net.online.BoardDisplay
import com.pafoid.skate.engine.net.online.BoardOrder
import com.pafoid.skate.engine.net.online.LeaderboardBackend
import com.pafoid.skate.engine.net.online.OnlineBoard
import com.pafoid.skate.engine.net.online.OnlineConfig
import com.pafoid.skate.engine.net.online.OnlineSettings
import com.pafoid.skate.engine.net.online.OnlineSettingsIssue
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import java.io.File
import java.util.Properties
import kotlin.io.path.createTempDirectory

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OnlineSettingsPanelTest {
    // Not @TempDir: copied engine assets can stay locked on Windows and fail JUnit's cleanup.
    private val dir = createTempDirectory("skate-online-panel").toFile()
    private val configBefore = OnlineConfig.settings
    private val session: EditorSession by lazy {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("OnlinePanel", dir, settings, prefabs).getOrThrow()
        headlessEditorSession(File(project.projectPath).parentFile)
    }

    @AfterAll
    fun cleanup() {
        OnlineConfig.settings = configBefore
        session.close()
        runCatching { dir.deleteRecursively() }
    }

    @Test
    fun panelEdits_RoundTripThroughSetOnlineSettings_KeepingProblemsInADraft_AndUndoRestores() {
        val project = session.project
        val before = project.online
        val draft = OnlineSettingsDraft { ProjectSettingsOps.setOnlineSettings.runInEditor(session, it) }

        // A URL alone has no game id: the operation would refuse it, so it stays in the draft.
        draft.edit(project.online, draft.shown(project.online).copy(serviceUrl = "https://online.example.com"))
        assertEquals(before, project.online)
        assertEquals(listOf(OnlineSettingsIssue.GAME_ID_INVALID), draft.pending?.issues())

        draft.edit(project.online, draft.shown(project.online).copy(gameId = "crashbang"))
        assertNull(draft.pending)
        assertEquals("https://online.example.com", project.online.serviceUrl)
        assertEquals("crashbang", project.online.gameId)
        assertEquals(project.online, OnlineConfig.settings)

        draft.edit(project.online, project.online.withBoardAdded())
        val timed = project.online.leaderboards[0]
            .copy(id = "time.trial", order = BoardOrder.ASCENDING, maxScore = 600_000)
        draft.edit(project.online, project.online.withBoard(0, timed))
        draft.edit(project.online, project.online.copy(leaderboardBackend = LeaderboardBackend.STEAM))
        assertEquals(listOf(timed), project.online.leaderboards)
        assertEquals(LeaderboardBackend.STEAM, project.online.leaderboardBackend)

        repeat(4) { session.undo() }
        assertEquals(before, project.online)
    }

    @Test
    fun aDraftIsShownInsteadOfTheSavedSettings_UntilDiscarded() {
        val published = ArrayList<OnlineSettings>()
        val draft = OnlineSettingsDraft { published += it }
        val saved = OnlineSettings()
        val broken = saved.copy(leaderboards = listOf(OnlineBoard(id = "a", minScore = 5, maxScore = 1)))
        draft.edit(saved, broken)
        assertEquals(broken, draft.shown(saved))
        assertTrue(published.isEmpty())
        draft.discard()
        assertEquals(saved, draft.shown(saved))
        draft.edit(saved, saved)
        assertTrue(published.isEmpty(), "an edit back to the saved settings publishes nothing")
    }

    @Test
    fun boardHelpers_AddAFreeId_ReplaceAndRemoveByIndex() {
        val one = OnlineSettings().withBoardAdded()
        val two = one.withBoardAdded()
        assertEquals(listOf("board1", "board2"), two.leaderboards.map { it.id })
        assertEquals(emptyList<OnlineSettingsIssue>(), two.issues())
        val renamed = two.withBoard(0, two.leaderboards[0].copy(id = "board3")).withBoardAdded()
        assertEquals(listOf("board3", "board2", "board1"), renamed.leaderboards.map { it.id })
        assertEquals(listOf("board3", "board1"), renamed.withoutBoard(1).leaderboards.map { it.id })
    }

    @Test
    fun scoreEdit_TakesWholeNumbers_AndRefusesTypos() {
        assertEquals(600_000L, scoreEdit(" 600000 "))
        assertEquals(-5L, scoreEdit("-5"))
        for (typo in listOf("", "1.5", "+3", "4*2", "99999999999999999999")) assertNull(scoreEdit(typo), typo)
    }

    @Test
    fun everyIssueAndChoice_HasAnEnglishAndFrenchString() {
        val keys = OnlineSettingsIssue.entries.map(::onlineIssueKey) +
            LeaderboardBackend.entries.flatMap { listOf(backendKey(it), backendKey(it) + ".tooltip") } +
            BoardOrder.entries.flatMap { listOf(orderKey(it), orderKey(it) + ".tooltip") } +
            BoardDisplay.entries.flatMap { listOf(displayKey(it), displayKey(it) + ".tooltip") }
        for (file in listOf("core.properties", "core_fr.properties")) {
            val table = Properties().apply {
                File("src/main/resources/editor/strings/$file").reader(Charsets.UTF_8).use(::load)
            }
            keys.forEach { assertTrue(table.containsKey(it), "$file: $it") }
        }
    }
}
