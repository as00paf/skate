package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.project.AndroidSettings
import com.pafoid.skate.engine.project.Project
import imgui.ImGui
import imgui.type.ImString
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager

/** Project Settings > Android: the APK's package id, and the keystore and key alias it is signed with. */
class AndroidSettingsPanel(
    private val strings: StringManager,
    private val eventSystem: EventSystem,
    private val logger: LoggerService,
    private val project: () -> Project?,
) {
    private val packageBuffer = ImString("", FIELD_CAPACITY)
    private val keystoreBuffer = ImString("", PATH_CAPACITY)
    private val aliasBuffer = ImString("", FIELD_CAPACITY)
    private var editingField: String? = null

    fun render() {
        val project = project() ?: return
        val current = project.android
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.android.description"))
        ImGui.popTextWrapPos()
        ImGui.spacing()

        MImGui.propertyRow(strings.getString("settings.project.android.package_id"), strings.getString("settings.project.android.package_id.desc")) {
            textField("package_id", packageBuffer, current.packageId, AndroidExport.packageId(project), "settings.project.android.package_id.desc") {
                publish(current.copy(packageId = it.trim()))
            }
        }
        if (AndroidExport.app(project).problems().isNotEmpty()) MImGui.warningText(strings.getString("lbl.export.issue.android_app_invalid"))

        MImGui.labeledSeparator(strings.getString("settings.project.android.signing"))
        MImGui.propertyRow(strings.getString("settings.project.android.keystore"), strings.getString("settings.project.android.keystore.desc")) {
            val browse = strings.label("btn.settings.project.android.keystore_browse")
            val debug = strings.label("btn.settings.project.android.keystore_debug")
            val row = TrailingButtons.begin(browse, debug)
            textField("keystore", keystoreBuffer, current.keystorePath, strings.getString("settings.project.android.keystore.hint"), "settings.project.android.keystore.desc") {
                publish(current.copy(keystorePath = it.trim()))
            }
            row.next()
            if (strings.tipped(ImGui.button(browse), "btn.settings.project.android.keystore_browse")) {
                chooseKeystore(project)?.let { publish(current.copy(keystorePath = it)) }
            }
            row.next()
            if (strings.tipped(ImGui.button(debug), "btn.settings.project.android.keystore_debug")) {
                editingField = null
                publish(current.copy(keystorePath = "", keyAlias = ""))
            }
        }
        if (!current.usesDebugKeystore) {
            MImGui.propertyRow(strings.getString("settings.project.android.key_alias"), strings.getString("settings.project.android.key_alias.desc")) {
                textField("key_alias", aliasBuffer, current.keyAlias, "", "settings.project.android.key_alias.desc") {
                    publish(current.copy(keyAlias = it.trim()))
                }
            }
            if (current.keyAlias.isBlank()) MImGui.warningText(strings.getString("lbl.export.issue.android_key_alias_missing"))
            if (AndroidExport.keystoreFile(project)?.isFile != true) MImGui.warningText(strings.getString("lbl.export.issue.android_keystore_missing"))
        }
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("settings.project.android.passwords_note"))
        ImGui.popTextWrapPos()
    }

    private fun publish(next: AndroidSettings) {
        val current = project()?.android ?: return
        if (next != current) eventSystem.publish(ProjectEvent.SetAndroidSettingsRequested(next))
    }

    private fun textField(field: String, buffer: ImString, shown: String, hint: String, tooltipKey: String, commit: (String) -> Unit) {
        if (editingField != field && buffer.get() != shown) buffer.set(shown)
        ImGui.setNextItemWidth(-1f)
        ImGui.inputTextWithHint("##android_$field", hint, buffer)
        strings.tippedWith(false, tooltipKey)
        if (ImGui.isItemActive()) editingField = field else if (editingField == field) editingField = null
        if (ImGui.isItemDeactivatedAfterEdit() && buffer.get() != shown) commit(buffer.get())
    }

    /** A keystore inside the project is saved relative to it, so the project can move. */
    private fun chooseKeystore(project: Project): String? = try {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        val chooser = JFileChooser(project.getProjectDirectory())
        chooser.fileSelectionMode = JFileChooser.FILES_ONLY
        chooser.fileFilter = javax.swing.filechooser.FileNameExtensionFilter(strings.getString("dialog.settings.project.android.keystores"), "jks", "keystore", "p12", "pfx")
        chooser.dialogTitle = strings.getString("dialog.settings.project.android.select_keystore")
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) keystorePathFor(project, chooser.selectedFile) else null
    } catch (e: Exception) {
        logger.logEditor("Error choosing a keystore: ${e.message}", LoggerService.LogLevel.ERROR)
        null
    }

    companion object {
        private const val FIELD_CAPACITY = 256
        private const val PATH_CAPACITY = 1024

        fun keystorePathFor(project: Project, file: File): String {
            val dir = project.getProjectDirectory().absoluteFile
            val absolute = file.absoluteFile
            return if (absolute.startsWith(dir)) absolute.relativeTo(dir).invariantSeparatorsPath else absolute.path
        }
    }
}
