package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorModal
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.GraphicsBackendField
import com.pafoid.skate.editor.imgui.InspectorLayout
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.components.wrappedWarning
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.project.ItemType
import com.pafoid.skate.editor.project.NewProject
import com.pafoid.skate.editor.project.ProjectWizard
import com.pafoid.skate.editor.systems.EditorPaths
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.project.FileType
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectTemplate
import com.pafoid.skate.templates.TemplateRegistry
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.flag.ImGuiInputTextFlags
import imgui.flag.ImGuiSelectableFlags
import imgui.flag.ImGuiStyleVar
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImBoolean
import imgui.type.ImInt
import imgui.type.ImString
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileFilter
import javax.swing.filechooser.FileNameExtensionFilter

class ProjectWizardWindow(
    engine: Engine,
    private val configuredLocation: () -> String? = { null },
) : EditorWindow("window.project_wizard") {

    private val logger = engine.logger
    private val stringManager = engine.stringManager
    private val eventSystem = engine.eventSystem

    val wizard: ProjectWizard = ProjectWizard()

    private val projectNameInput = ImString(128)
    private var nameFieldActive = false
    private val projectPathInput = ImString(512)
    private val customFps = ImInt(60)

    override val icon: String = Icons.PLUS

    private companion object {
        const val TEMPLATES_WIDTH = 190f
        const val CARD_HEIGHT = 44f
        const val CUSTOM_FPS_WIDTH = 90f
        const val FORM_WIDTH = 670f
        const val STRUCTURE_PANEL_MARGIN = 24f
    }

    override fun imgui() = modal.render()

    internal fun pressClose(): Boolean = modal.pressClose()

    override fun onClosed() {
        wizard.recheckSuggestion()
    }

    private val modal = object : EditorModal(stringManager, Icons.PLUS, minWidth = FORM_WIDTH + 24f) {
        override val titleKey = "wizard.project.title"
        override val wantsOpen: Boolean get() = isOpen.get()
        override val helpWindow: EditorWindow get() = this@ProjectWizardWindow

        override fun content() {
            if (!isOpen.get()) {
                ImGui.closeCurrentPopup()
                return
            }
            renderForm()
        }

        override fun buttons() = listOf(
            FooterButton("wizard.project.open_existing", FooterButton.Role.SECONDARY, closes = false) {
                openExistingProjectDialog()
            },
            FooterButton("wizard.project.cancel", FooterButton.Role.CANCEL) {
                isOpen.set(false)
                wizard.reset()
                projectNameInput.set("")
                projectPathInput.set("")
                customFps.set(60)
            },
            FooterButton("wizard.project.create", FooterButton.Role.PRIMARY, enabled = wizard.canCreate(), closes = false) {
                createProject()
            },
        )
    }

    private fun renderForm() {
        val height = 430f
        val templates = templatesWidth()
        ImGui.beginChild("##wizard_templates", templates, height, true)
        renderTemplateCards()
        ImGui.endChild()
        ImGui.sameLine()
        ImGui.beginChild("##wizard_settings", FORM_WIDTH - templates, height, false)
        ImGui.pushTextWrapPos(0f)
        renderNameAndLocation()
        ImGui.separator()
        renderSettings()
        ImGui.popTextWrapPos()
        ImGui.separator()
        ImGui.textWrapped(stringManager.getString(wizard.template.descriptionKey))
        ImGui.spacing()
        renderProjectStructurePreview()
        ImGui.endChild()
    }

    private fun templatesWidth(): Float {
        val style = ImGui.getStyle()
        val widest = TemplateRegistry.all().maxOf { ImGui.calcTextSize(cardText(it)).x }
        return maxOf(TEMPLATES_WIDTH, widest + style.windowPaddingX * 2f + style.scrollbarSize)
    }

    private fun cardText(template: ProjectTemplate) = "${template.icon}  ${stringManager.getString(template.nameKey)}"

    private fun renderTemplateCards() {
        ImGui.text(stringManager.getString("wizard.project.templates"))
        ImGui.separator()
        ImGui.pushStyleVar(ImGuiStyleVar.SelectableTextAlign, 0f, 0.5f)
        for (template in TemplateRegistry.all()) {
            val label = "${cardText(template)}###template.${template.id}"
            if (ImGui.selectable(label, template.id == wizard.templateId, ImGuiSelectableFlags.None, 0f, CARD_HEIGHT)) {
                wizard.templateId = template.id
            }
            Tooltips.text(stringManager.getString(template.descriptionKey))
        }
        ImGui.popStyleVar()
    }

    private fun renderNameAndLocation() {
        if (projectPathInput.get().isBlank()) projectPathInput.set(defaultLocation())
        wizard.setProjectLocation(projectPathInput.get())
        if (!nameFieldActive) wizard.nameSuggestion()?.let { projectNameInput.set(it) }

        ImGui.text(stringManager.getString("wizard.project.name"))
        ImGui.pushItemWidth(-1f)
        ImGui.inputText("##ProjectName", projectNameInput, ImGuiInputTextFlags.AutoSelectAll)
        nameFieldActive = ImGui.isItemActive()
        Tooltips.text(stringManager.getString("wizard.project.name.tooltip"))
        ImGui.popItemWidth()

        wizard.setProjectName(projectNameInput.get())
        if (projectNameInput.get().isNotBlank()) {
            if (!wizard.isProjectNameValid()) {
                MImGui.errorText("${Icons.WINDOW_CLOSE} ${stringManager.getString("wizard.project.invalid_chars")}")
            } else {
                MImGui.successText("${Icons.CHECK} ${stringManager.getString("wizard.project.valid_name")}")
            }
        }

        ImGui.text(stringManager.getString("wizard.project.location"))
        val locationRow = TrailingButtons.begin(stringManager.getString("wizard.project.browse"))
        ImGui.inputText("##ProjectPath", projectPathInput, ImGuiInputTextFlags.None)
        locationRow.next()
        if (stringManager.tipped(ImGui.button(stringManager.getString("wizard.project.browse")), "wizard.project.browse")) {
            browseForFolder()
        }

        wizard.setProjectLocation(projectPathInput.get())
        if (wizard.projectPath.isNotBlank()) {
            val problem = wizard.locationProblem()
            if (problem != null) {
                MImGui.errorText("${Icons.WINDOW_CLOSE} ${stringManager.getString(problem)}")
            } else if (wizard.projectFileExists()) {
                MImGui.errorText("${Icons.WINDOW_CLOSE} ${stringManager.getString("wizard.project.exists", wizard.projectName)}")
            } else {
                MImGui.successText("${Icons.CHECK} ${stringManager.getString("wizard.project.valid_location")}")
                if (wizard.isTargetFolderNonEmpty()) MImGui.warningText(stringManager.getString("wizard.project.folder_not_empty"))
            }
        }
    }

    private fun renderSettings() {
        renderTargetFps()
        renderPhysicsBackend()
        GraphicsBackendField.render(stringManager, wizard.graphicsBackend)?.let { wizard.graphicsBackend = it }
        renderSplash()

        toggleSetting("wizard.project.copy_engine_defaults", wizard.copyEngineDefaults) { wizard.copyEngineDefaults = it }
        toggleSetting("wizard.project.ai_files", wizard.includeAiFiles) { wizard.includeAiFiles = it }
        toggleSetting("wizard.project.version_control", wizard.versionControl) { wizard.versionControl = it }
    }

    private fun toggleSetting(key: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val box = ImBoolean(value)
        if (ImGui.checkbox(stringManager.label(key), box)) onChange(box.get())
        Tooltips.text(stringManager.getString("$key.tooltip"))
    }

    private fun settingRow(key: String, control: () -> Unit) =
        MImGui.propertyRow(stringManager.getString(key), stringManager.getString("$key.tooltip"), widget = control)

    private fun renderTargetFps() {
        settingRow("wizard.project.target_fps") {
            if (ImGui.radioButton(stringManager.label("wizard.project.target_fps.uncapped"), wizard.targetFps == 0)) wizard.targetFps = 0
            ImGui.sameLine()
            if (ImGui.radioButton(stringManager.label("lbl.export.target_fps.custom"), wizard.targetFps != 0)) {
                wizard.targetFps = customFps.get()
            }
            if (wizard.targetFps != 0) {
                MImGui.sameLineIfFits(CUSTOM_FPS_WIDTH)
                ImGui.setNextItemWidth(CUSTOM_FPS_WIDTH)
                if (ImGui.inputInt("##wizard_fps", customFps, 0, 0)) wizard.targetFps = customFps.get()
            }
        }
        if (wizard.targetFps != 0 && !wizard.isTargetFpsValid()) {
            MImGui.errorText(stringManager.getString("wizard.project.fps_invalid"))
        }
    }

    private fun renderPhysicsBackend() {
        settingRow("lbl.export.physics_backend") {
            val current = stringManager.getString(ExportWizardWindow.physicsKey(wizard.physicsBackend))
            if (ImGui.beginCombo("##wizard_physics_backend", current)) {
                for (backend in PhysicsBackend.entries) {
                    if (ImGui.selectable(stringManager.getString(ExportWizardWindow.physicsKey(backend)), backend == wizard.physicsBackend)) {
                        wizard.physicsBackend = backend
                    }
                }
                ImGui.endCombo()
            }
            Tooltips.text(stringManager.getString("lbl.export.physics_backend.tooltip"))
        }
        if (wizard.physicsBackend == PhysicsBackend.JOLT) {
            wrappedWarning(stringManager.getString("wizard.project.physics_backend.jolt_note"))
        }
    }

    private fun renderSplash() {
        settingRow("wizard.project.splash") {
            if (stringManager.tipped(ImGui.button(stringManager.label("wizard.project.splash_pick")), "wizard.project.splash_pick")) browseForSplash()
            ImGui.sameLine()
            if (wizard.splashImage != null) {
                if (stringManager.tipped(ImGui.button(stringManager.label("wizard.project.splash_clear")), "wizard.project.splash_clear")) {
                    wizard.splashImage = null
                }
                ImGui.sameLine()
            }
            val name = wizard.splashImage?.name ?: stringManager.getString("wizard.project.splash_default")
            val shown = InspectorLayout.fit(name, ImGui.getContentRegionAvailX()) { ImGui.calcTextSize(it).x }
            ImGui.textUnformatted(shown)
            if (shown != name) Tooltips.always(name)
        }
        if (!wizard.isSplashValid()) MImGui.errorText(stringManager.getString("wizard.project.splash_invalid"))
    }

    private fun browseForSplash() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            val fileChooser = JFileChooser()
            fileChooser.dialogTitle = stringManager.getString("wizard.project.splash")
            fileChooser.fileFilter = FileNameExtensionFilter("PNG, JPG", *NewProjectSettings.SPLASH_EXTENSIONS.toTypedArray())
            if (fileChooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) wizard.splashImage = fileChooser.selectedFile
        } catch (e: Exception) {
            logger.logEditor("Error choosing the splash image: ${e.message}", LogLevel.ERROR)
        }
    }

    private fun renderProjectStructurePreview() {
        val structureItems = wizard.getProjectStructureItems()
        val panelPadding = 8f
        val itemHeight = 18f
        val headerHeight = 26f
        val panelHeight = headerHeight + (structureItems.size * itemHeight) + (panelPadding * 3)
        val panelWidth = FORM_WIDTH - templatesWidth() - STRUCTURE_PANEL_MARGIN

        ImGui.pushStyleColor(ImGuiCol.Border, 0.35f, 0.35f, 0.35f, 1f)
        ImGui.pushStyleColor(ImGuiCol.ChildBg, 0.1f, 0.1f, 0.1f, 0.6f)
        ImGui.beginChild("StructurePanel", panelWidth, panelHeight, true, ImGuiWindowFlags.None)

        ImGui.pushStyleColor(ImGuiCol.Text, 0.85f, 0.85f, 0.85f, 1f)
        ImGui.text("${Icons.FOLDER} ${stringManager.getString("wizard.project.project_structure")}")
        ImGui.popStyleColor()
        ImGui.separator()
        ImGui.spacing()

        val projectName = wizard.projectName.ifBlank { stringManager.getString("wizard.project.default_project_name") }

        ImGui.pushStyleColor(ImGuiCol.Text, 0.9f, 0.8f, 0.4f, 1f)
        ImGui.text("  ${Icons.FOLDER_OPEN} $projectName/")
        ImGui.popStyleColor()
        ImGui.indent()

        for (item in structureItems) {
            val (icon, textColor) = when (item.type) {
                ItemType.DIRECTORY ->
                    Icons.FOLDER to Triple(0.9f, 0.75f, 0.3f)
                ItemType.FILE ->
                    Icons.EDIT to Triple(0.5f, 0.8f, 0.95f)
            }

            ImGui.pushStyleColor(ImGuiCol.Text, textColor.first, textColor.second, textColor.third, 1f)
            ImGui.text("$icon ${item.name}")
            ImGui.popStyleColor()
        }

        ImGui.unindent()
        ImGui.endChild()
        ImGui.popStyleColor(2)
    }

    private fun defaultLocation(): String =
        EditorPaths.projectsDir(configuredLocation()).also { it.mkdirs() }.absolutePath

    private fun openExistingProjectDialog() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())

            val fileChooser = JFileChooser()
            fileChooser.fileSelectionMode = JFileChooser.FILES_ONLY
            fileChooser.dialogTitle = stringManager.getString("wizard.project.open_existing_title")
            fileChooser.addChoosableFileFilter(object : FileFilter() {
                override fun accept(file: File): Boolean {
                    return file.isDirectory || file.extension in FileType.PROJECT_FILE.extensions
                }
                override fun getDescription(): String {
                    return "SkateSim Projects (*.skateproject)"
                }
            })

            val result = fileChooser.showOpenDialog(null)
            if (result == JFileChooser.APPROVE_OPTION) {
                val projectFile = fileChooser.selectedFile
                logger.logEditor("Opening project: ${projectFile.absolutePath}")
                EditorViews.project.open(projectFile.absolutePath)
            }
        } catch (e: Exception) {
            logger.logEditor("Error opening project dialog: ${e.message}", LogLevel.ERROR)
        }
    }

    private fun browseForFolder() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())

            val fileChooser = JFileChooser()
            fileChooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            fileChooser.dialogTitle = stringManager.getString("dialog.select_project_location")

            val result = fileChooser.showOpenDialog(null)
            if (result == JFileChooser.APPROVE_OPTION) {
                val folder = fileChooser.selectedFile
                projectPathInput.set(folder.absolutePath)
                wizard.setProjectLocation(folder.absolutePath)
            }
        } catch (e: Exception) {
            logger.logEditor("Error browsing for folder: ${e.message}")
        }
    }

    private fun createProject() {
        val name = wizard.projectName
        val path = File(wizard.projectPath)

        logger.logEditor("Creating project: $name at ${path.absolutePath}")
        EditorViews.project.create(NewProject(name, path.absolutePath, wizard.settings()))
    }
}
