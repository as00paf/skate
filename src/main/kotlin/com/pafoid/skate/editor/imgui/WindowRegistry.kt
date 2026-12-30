package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.assetimport.osm.map.OsmMapServices
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.help.HelpArticleLoader
import com.pafoid.skate.editor.help.HelpArticleSource
import com.pafoid.skate.editor.help.HelpRouter
import com.pafoid.skate.editor.operations.AchievementOps
import com.pafoid.skate.editor.operations.AssetOps
import com.pafoid.skate.editor.operations.CurrencyOps
import com.pafoid.skate.editor.operations.GameDataIds
import com.pafoid.skate.editor.operations.QuestOps
import com.pafoid.skate.editor.operations.ShopOps
import com.pafoid.skate.editor.operations.SkillOps
import com.pafoid.skate.editor.operations.WeaponOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.editor.operations.succeeded
import com.pafoid.skate.editor.scenarios.ScenarioProcess
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.actions.ImportCacheActions
import com.pafoid.skate.editor.ui.windows.animation.AnimationEditorWindow
import com.pafoid.skate.editor.ui.windows.animation.AnimatorWindow
import com.pafoid.skate.editor.ui.windows.animation.VideoToAnimationWindow
import com.pafoid.skate.editor.ui.windows.assetBrowser.AssetBrowserWindow
import com.pafoid.skate.editor.ui.windows.assetStore.AssetStoreWindow
import com.pafoid.skate.editor.ui.windows.assets.AiProfileFileInspector
import com.pafoid.skate.editor.ui.windows.assets.BlenderImportPanel
import com.pafoid.skate.editor.ui.windows.assets.ConfigFileInspector
import com.pafoid.skate.editor.ui.windows.assets.ConfigFileKind
import com.pafoid.skate.editor.ui.windows.assets.DamageTypeFileInspector
import com.pafoid.skate.editor.ui.windows.assets.FontImportPanel
import com.pafoid.skate.editor.ui.windows.assets.FractureFileInspector
import com.pafoid.skate.editor.ui.windows.assets.ItemFileInspector
import com.pafoid.skate.editor.ui.windows.assets.MaterialFileInspector
import com.pafoid.skate.editor.ui.windows.assets.ModelImportPanel
import com.pafoid.skate.editor.ui.windows.assets.SoundImportPanel
import com.pafoid.skate.editor.ui.windows.assets.TextureImportPanel
import com.pafoid.skate.editor.ui.windows.audio.AudioInspectorWindow
import com.pafoid.skate.editor.ui.windows.debug.CommandHistoryWindow
import com.pafoid.skate.editor.ui.windows.debug.ConsoleWindow
import com.pafoid.skate.editor.ui.windows.debug.ProfilerWindow
import com.pafoid.skate.editor.ui.windows.help.HelpWindow
import com.pafoid.skate.editor.ui.windows.input.KeyBindingsWindow
import com.pafoid.skate.editor.ui.windows.osm.CityImportWindow
import com.pafoid.skate.editor.ui.windows.play.PlayChangesDialog
import com.pafoid.skate.editor.ui.windows.project.AchievementsWindow
import com.pafoid.skate.editor.ui.windows.project.CurrenciesWindow
import com.pafoid.skate.editor.ui.windows.project.ExportWizardWindow
import com.pafoid.skate.editor.ui.windows.project.ProjectSettingsWindow
import com.pafoid.skate.editor.ui.windows.project.ProjectWindow
import com.pafoid.skate.editor.ui.windows.project.ProjectWizardWindow
import com.pafoid.skate.editor.ui.windows.project.QuestsWindow
import com.pafoid.skate.editor.ui.windows.project.ShopsWindow
import com.pafoid.skate.editor.ui.windows.project.WeaponsWindow
import com.pafoid.skate.editor.ui.windows.project.skills.SkillsWindow
import com.pafoid.skate.editor.ui.windows.rendergraph.RenderGraphWindow
import com.pafoid.skate.editor.ui.windows.scene.GameViewWindow
import com.pafoid.skate.editor.ui.windows.scene.PlacementWindow
import com.pafoid.skate.editor.ui.windows.scene.PostProcessWindow
import com.pafoid.skate.editor.ui.windows.scene.PropertiesWindow
import com.pafoid.skate.editor.ui.windows.scene.SceneHierarchyWindow
import com.pafoid.skate.editor.ui.windows.scripting.ScriptEditorWindow
import com.pafoid.skate.editor.ui.windows.scripting.ShellWindow
import com.pafoid.skate.editor.ui.windows.search.SearchEverywhereWindow
import com.pafoid.skate.editor.ui.windows.settings.EditorSettingsWindow
import com.pafoid.skate.editor.ui.windows.tests.ScenarioTests
import com.pafoid.skate.editor.ui.windows.tests.ScenarioTestsWindow
import com.pafoid.skate.editor.ui.windows.vcs.BranchStatusButton
import com.pafoid.skate.editor.ui.windows.vcs.CommitDialog
import com.pafoid.skate.editor.ui.windows.vcs.ConflictsDialog
import com.pafoid.skate.editor.ui.windows.vcs.VcsModals
import com.pafoid.skate.editor.ui.windows.vcs.VersionControlWindow
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.systems.InputSystem
import java.io.File
import java.util.concurrent.Executors

class WindowRegistry(
    engine: Engine,
    editor: Editor,
    projectManager: ProjectManager,
) {
    private val gameDataIds = GameDataIds(editor.editorSession)
    private val osmMap = OsmMapServices({ editor.settingsManager.editorSettings })
    private val session = editor.editorSession

    private val importCache = ImportCacheActions(session, reimportBlend = editor.blenderSync::reimport)

    private val saveConfig: (File, String) -> Boolean = { file, text ->
        AssetOps.saveConfigFile.runInEditor(session, AssetOps.ConfigFile(null, text, file)).succeeded
    }

    private val scenarioProcess = ScenarioProcess { message, level, source ->
        engine.logger.log(message, level, source)
    }

    private val scenarioTests = ScenarioTests(
        projectManager::getProjectDirectory,
        { paths, cancel, onResult -> scenarioProcess.run(session.projectFile, paths, cancel, onResult) },
        Executors.newSingleThreadExecutor { r -> Thread(r, "scenario-tests").apply { isDaemon = true } },
    )

    private val vcsModals = VcsModals(engine.stringManager, engine.eventSystem, editor.vcsSession)

    val windows: List<EditorWindow> = listOf(
        SceneHierarchyWindow(engine, projectManager::hasProject),
        PropertiesWindow(engine, projectManager::hasProject, listOf(BlenderImportPanel(engine.stringManager, editor.blenderSync), ConfigFileInspector(engine.stringManager, saveConfig) { _, kind -> if (kind == ConfigFileKind.ACTIONS) engine.systemManager.getSystem<InputSystem>()?.reloadProjectActions() }, MaterialFileInspector(engine, editor.editorSession), ItemFileInspector(engine, saveConfig), DamageTypeFileInspector(engine.stringManager, saveConfig), AiProfileFileInspector(engine.stringManager, saveConfig), FractureFileInspector(engine.stringManager, saveConfig), SoundImportPanel(engine.stringManager) { file, value -> AssetOps.setSoundImport.runInEditor(session, AssetOps.ImportSettings(null, file, value)).succeeded }, TextureImportPanel(engine.stringManager) { file, value -> AssetOps.setTextureImport.runInEditor(session, AssetOps.ImportSettings(null, file, value)).succeeded }, ModelImportPanel(engine.stringManager) { file, value -> AssetOps.setModelImport.runInEditor(session, AssetOps.ImportSettings(null, file, value)).succeeded }, FontImportPanel(engine.stringManager) { file, value -> AssetOps.setFontImport.runInEditor(session, AssetOps.ImportSettings(null, file, value)).succeeded })),
        GameViewWindow(engine, editor, projectManager::hasProject, projectManager::getProjectDirectory),
        AssetBrowserWindow(engine, editor.undoRedoManager),
        ProfilerWindow(engine.stringManager),
        ConsoleWindow(engine),
        EditorSettingsWindow(
            editor.settingsManager, engine.stringManager, importCache, testBlender = editor.blenderSync::test,
            clearMapCache = osmMap::clearCache,
        ) { EditorViews.windows.show("window.keybindings") },
        ProjectSettingsWindow(engine, editor.settingsManager, projectManager, editor.undoRedoManager),
        KeyBindingsWindow(engine, editor.settingsManager, engine.stringManager, projectManager),
        CommandHistoryWindow(engine, editor.undoRedoManager),
        RenderGraphWindow(engine),
        PostProcessWindow(engine, hasProject = projectManager::hasProject),
        PlacementWindow(engine, hasProject = projectManager::hasProject),
        AchievementsWindow(engine, hasProject = projectManager::hasProject) { AchievementOps.service(session) },
        QuestsWindow(engine, hasProject = projectManager::hasProject) { QuestOps.service(session) },
        SkillsWindow(engine, hasProject = projectManager::hasProject) { SkillOps.service(session) },
        CurrenciesWindow(engine, hasProject = projectManager::hasProject) { CurrencyOps.service(session) },
        WeaponsWindow(engine, gameDataIds, hasProject = projectManager::hasProject) { WeaponOps.library(session) },
        ShopsWindow(engine, gameDataIds, hasProject = projectManager::hasProject) { ShopOps.service(session) },
        PlayChangesDialog(engine, editor.playModeHandler.playChangesReview, editor.playModeHandler::keepPlayChanges),
        SearchEverywhereWindow(engine, projectManager::getProjectDirectory),
        ProjectWizardWindow(engine) { editor.settingsManager.editorSettings.defaultProjectsPath },
        AudioInspectorWindow(engine, projectManager),
        ProjectWindow(engine, projectManager, reimport = importCache::reimport),
        ScriptEditorWindow(engine, projectManager, editor.settingsManager, conflicts = editor.diskConflicts).also {
            EditorViews.scripts = it.controls
            editor.unsavedAssets.register(it::unsavedAssets)
        },
        ShellWindow(engine, projectManager),
        VersionControlWindow(engine, projectManager, editor.vcsSession, vcsModals),
        ScenarioTestsWindow(engine, scenarioTests, projectManager::hasProject) {
            editor.closeGuard.mayLoseChanges || projectManager.hasUnsavedSettings
        },
        CommitDialog(engine, editor.vcsSession, vcsModals, projectManager::hasProject),
        ConflictsDialog(engine, editor.vcsSession, vcsModals),
        ExportWizardWindow(engine, projectManager, editor.settingsManager),
        CityImportWindow(engine, projectManager, osmMap),
        AssetStoreWindow(engine, projectManager, blenderPath = { editor.settingsManager.editorSettings.blenderPath }),
        VideoToAnimationWindow(engine, editor, projectManager),
        AnimationEditorWindow(engine, editor, projectManager),
        AnimatorWindow(engine, editor, projectManager),
        HelpWindow(
            engine.stringManager,
            HelpArticleLoader(HelpArticleSource.default()),
            windowFor = { topic -> getWindow("window.$topic") },
            openWindow = { name -> EditorViews.windows.show(name) },
        ),
    )

    val helpWindow: HelpWindow get() = windows.filterIsInstance<HelpWindow>().first()

    val dockableWindows: List<EditorWindow> get() = dockable(windows)

    init {
        engine.eventSystem.subscribe<ProjectEvent.Closed> { scenarioTests.stop() }
        HelpRouter.open = { topic -> helpWindow.openTopic(topic) }
        HelpRouter.renderInline = { topic -> helpWindow.renderInline(topic) }
    }

    val menuBar = EditorMenuBar(engine, editor, this, projectManager)
    val statusBar = EditorStatusBar(
        engine,
        BranchStatusButton(
            engine.stringManager, editor.vcsSession, vcsModals,
            hasProject = projectManager::hasProject,
            playing = { engine.runtimePlaying },
            unsavedChanges = { editor.closeGuard.mayLoseChanges },
        ),
        vcsModals,
    )

    fun getWindow(key: String): EditorWindow? {
        return windows.find { it.name == key }
    }

    fun dialog(name: String): EditorDialog? = windows.filterIsInstance<EditorDialog>().find { it.name == name }

    fun hideAllWindows() {
        windows.forEach { it.isOpen.set(false) }
    }

    fun showDefaultWindows() {
        windows.forEach { it.isOpen.set(it.isDefault) }
    }

    companion object {
        fun dockable(windows: List<EditorWindow>): List<EditorWindow> = windows.filter { it !is EditorDialog }
    }
}
