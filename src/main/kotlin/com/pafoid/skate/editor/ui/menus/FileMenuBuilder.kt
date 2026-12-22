package com.pafoid.skate.editor.ui.menus

import com.pafoid.skate.editor.imgui.HamburgerMenuRenderer
import com.pafoid.skate.editor.imgui.MenuAction
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.osm.CityImportWindow
import com.pafoid.skate.editor.ui.windows.project.ExportWizardWindow
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui

class FileMenuBuilder(
    private val stringManager: StringManager,
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
) {
    fun render() = HamburgerMenuRenderer.menu(stringManager, HamburgerMenuModel.FILE, ::action) { renderRecentProjects() }

    private fun action(id: String): MenuAction? {
        val hasProject = projectManager.hasProject()
        return when (id) {
            "new_project" -> MenuAction { EditorViews.windows.show("window.project_wizard") }
            "close_project" -> MenuAction(hasProject) { EditorViews.project.closeProject() }
            "update_ai_files" -> MenuAction(hasProject) { EditorViews.session?.let { AiFilesUpdate(it).run() } }
            "import_city" -> MenuAction(hasProject) { EditorViews.windows.show(CityImportWindow.NAME) }
            "export" -> MenuAction(hasProject) { EditorViews.windows.show(ExportWizardWindow.NAME) }
            "quit" -> MenuAction { EditorViews.app.quit() }
            else -> null
        }
    }

    /** Recent projects other than the open one; their names are data, not translated labels. */
    private fun renderRecentProjects() {
        val currentPath = projectManager.currentProject?.getProjectFile()?.absolutePath
        val recent = settingsManager.recentProjects.filter { it.projectPath != currentPath }
        if (recent.isEmpty()) {
            ImGui.textDisabled(stringManager.getString("lbl.no_recent_projects"))
            return
        }
        recent.forEachIndexed { i, project ->
            if (ImGui.menuItem("${project.name}##recent_$i")) {
                EditorViews.windows.hide("window.project_wizard")
                EditorViews.project.open(project.projectPath)
            }
            Tooltips.always(project.projectPath)
        }
    }
}
