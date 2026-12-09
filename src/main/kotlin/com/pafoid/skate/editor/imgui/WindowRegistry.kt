package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.windows.animation.AnimationEditorWindow
import com.pafoid.skate.editor.ui.windows.animation.AnimatorWindow
import com.pafoid.skate.editor.ui.windows.assetBrowser.AssetBrowserWindow
import com.pafoid.skate.editor.ui.windows.audio.AudioInspectorWindow
import com.pafoid.skate.editor.ui.windows.assets.BlenderImportPanel
import com.pafoid.skate.editor.ui.windows.assets.ConfigFileInspector
import com.pafoid.skate.editor.ui.windows.assets.DamageTypeFileInspector
import com.pafoid.skate.editor.ui.windows.assets.AiProfileFileInspector
import com.pafoid.skate.editor.ui.windows.assets.ConfigFileKind
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.editor.ui.windows.assets.MaterialFileInspector
import com.pafoid.skate.editor.ui.windows.assets.ItemFileInspector
import com.pafoid.skate.editor.ui.windows.assets.FractureFileInspector
import com.pafoid.skate.editor.ui.windows.assets.FontImportPanel
import com.pafoid.skate.editor.ui.windows.assets.SoundImportPanel
import com.pafoid.skate.editor.ui.windows.assets.ModelImportPanel
import com.pafoid.skate.editor.ui.windows.assets.TextureImportPanel
import com.pafoid.skate.editor.commands.project.SaveFontImportSettingsCommand
import com.pafoid.skate.editor.commands.project.SaveSoundImportSettingsCommand
import com.pafoid.skate.editor.commands.project.SaveModelImportSettingsCommand
import com.pafoid.skate.editor.commands.project.SaveTextureImportSettingsCommand
import com.pafoid.skate.editor.ui.windows.debug.CommandHistoryWindow
import com.pafoid.skate.editor.ui.windows.debug.ConsoleWindow
import com.pafoid.skate.editor.ui.windows.settings.EditorSettingsWindow
import com.pafoid.skate.editor.assetimport.osm.map.OsmMapServices
import com.pafoid.skate.editor.ui.windows.osm.CityImportWindow
import com.pafoid.skate.editor.ui.windows.project.ExportWizardWindow
import com.pafoid.skate.editor.ui.windows.animation.VideoToAnimationWindow
import com.pafoid.skate.editor.events.WindowAction
import com.pafoid.skate.editor.help.HelpArticleLoader
import com.pafoid.skate.editor.help.HelpArticleSource
import com.pafoid.skate.editor.help.HelpRouter
import com.pafoid.skate.editor.ui.windows.scene.GameViewWindow
import com.pafoid.skate.editor.ui.windows.help.HelpWindow
import com.pafoid.skate.editor.ui.windows.input.KeyBindingsWindow
import com.pafoid.skate.editor.ui.windows.debug.ProfilerWindow
import com.pafoid.skate.editor.ui.windows.project.ProjectSettingsWindow
import com.pafoid.skate.editor.ui.windows.project.ProjectWindow
import com.pafoid.skate.editor.ui.windows.project.ProjectWizardWindow
import com.pafoid.skate.editor.ui.windows.scene.PropertiesWindow
import com.pafoid.skate.editor.ui.windows.rendergraph.RenderGraphWindow
import com.pafoid.skate.editor.ui.windows.scene.PostProcessWindow
import com.pafoid.skate.editor.ui.windows.scene.SceneHierarchyWindow
import com.pafoid.skate.editor.ui.windows.search.SearchEverywhereWindow
import com.pafoid.skate.editor.ui.windows.scripting.ScriptEditorWindow
import com.pafoid.skate.editor.ui.windows.scripting.ShellWindow
import com.pafoid.skate.editor.ui.windows.vcs.VersionControlWindow
import com.pafoid.skate.editor.ui.windows.vcs.BranchStatusButton
import com.pafoid.skate.editor.ui.windows.vcs.CommitDialog
import com.pafoid.skate.editor.ui.windows.vcs.ConflictsDialog
import com.pafoid.skate.editor.ui.windows.vcs.VcsModals
import com.pafoid.skate.editor.ui.windows.assetStore.AssetStoreWindow
import com.pafoid.skate.engine.core.Engine

class WindowRegistry(
    engine: Engine,
    editor: Editor,
    projectManager: ProjectManager,
) {
    /** The map back end of City from OpenStreetMap (EDT-71), shared with Editor Settings' Clear map cache. */
    private val osmMap = OsmMapServices({ editor.settingsManager.editorSettings })

    /** The Git confirmations (EDT-79), shared by the branch button, the Commit dialog and the Git log. */
    private val vcsModals = VcsModals(engine.stringManager, engine.eventSystem, editor.vcsSession)

    val windows: List<EditorWindow> = listOf(
        SceneHierarchyWindow(engine, editor.clipboardService, projectManager::hasProject),
        PropertiesWindow(engine, projectManager::hasProject, listOf(BlenderImportPanel(engine.stringManager, editor.blenderSync), ConfigFileInspector(engine.stringManager, editor.undoRedoManager::executeCommand) { _, kind -> if (kind == ConfigFileKind.ACTIONS) engine.systemManager.getSystem<InputSystem>()?.reloadProjectActions() }, MaterialFileInspector(engine, editor.undoRedoManager::executeCommand), ItemFileInspector(engine, editor.undoRedoManager::executeCommand), DamageTypeFileInspector(engine.stringManager, editor.undoRedoManager::executeCommand), AiProfileFileInspector(engine.stringManager, editor.undoRedoManager::executeCommand), FractureFileInspector(engine.stringManager, editor.undoRedoManager::executeCommand), SoundImportPanel(engine.stringManager, editor.undoRedoManager::executeCommand) { file, value -> SaveSoundImportSettingsCommand(file, value, projectManager.assetRegistry()) }, TextureImportPanel(engine.stringManager, editor.undoRedoManager::executeCommand) { file, value -> SaveTextureImportSettingsCommand(file, value, projectManager.assetRegistry(), engine.assetsManager::reimportTexture) }, ModelImportPanel(engine.stringManager, editor.undoRedoManager::executeCommand) { file, value -> SaveModelImportSettingsCommand(file, value, projectManager.assetRegistry(), engine.assetsManager::reimportModel) }, FontImportPanel(engine.stringManager, editor.undoRedoManager::executeCommand) { file, value -> SaveFontImportSettingsCommand(file, value, projectManager.assetRegistry()) })),
        GameViewWindow(engine, editor, projectManager::hasProject, projectManager::getProjectDirectory),
        AssetBrowserWindow(engine, editor.undoRedoManager),
        ProfilerWindow(engine.stringManager),
        ConsoleWindow(engine),
        EditorSettingsWindow(editor.settingsManager, engine.stringManager, testBlender = editor.blenderSync::test, clearMapCache = osmMap::clearCache) { engine.eventSystem.publish(WindowAction.Show("window.keybindings")) },
        ProjectSettingsWindow(engine, editor.settingsManager, projectManager),
        KeyBindingsWindow(engine, editor.settingsManager, engine.stringManager, projectManager),
        CommandHistoryWindow(engine, editor.undoRedoManager),
        RenderGraphWindow(engine),
        PostProcessWindow(engine, hasProject = projectManager::hasProject),
        SearchEverywhereWindow(engine, projectManager::getProjectDirectory),
        ProjectWizardWindow(engine) { editor.settingsManager.editorSettings.defaultProjectsPath },
        AudioInspectorWindow(engine, projectManager),
        ProjectWindow(engine, projectManager),
        ScriptEditorWindow(engine, projectManager, editor.settingsManager),
        ShellWindow(engine, projectManager),
        VersionControlWindow(engine, projectManager, editor.vcsSession, vcsModals),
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
            openWindow = { name -> engine.eventSystem.publish(WindowAction.Show(name)) },
        ),
    )

    val helpWindow: HelpWindow get() = windows.filterIsInstance<HelpWindow>().first()

    /** Windows listed in View > Windows and stored in the layout; dialogs are excluded. */
    val dockableWindows: List<EditorWindow> get() = dockable(windows)

    init {
        // Every `?`, tab-menu Help and Help menu item opens the one Help window (EDT-68).
        HelpRouter.open = { topic -> helpWindow.openTopic(topic) }
        HelpRouter.renderInline = { topic -> helpWindow.renderInline(topic) }
    }

    val menuBar = EditorMenuBar(engine, editor, this, projectManager)
    val statusBar = EditorStatusBar(
        engine,
        BranchStatusButton(
            engine.stringManager, engine.eventSystem, editor.vcsSession, vcsModals,
            hasProject = projectManager::hasProject,
            playing = { engine.runtimePlaying },
            unsavedScenes = { engine.sceneManager.openScenes.any { it.isDirty } },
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
