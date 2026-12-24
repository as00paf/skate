package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.commands.project.TargetFpsChoices
import com.pafoid.skate.editor.events.ProjectEvent
import com.pafoid.skate.editor.imgui.DialogFooter
import com.pafoid.skate.editor.imgui.EditorDialog
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.GraphicsBackendField
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.ProjectSettingsOps.Splash
import com.pafoid.skate.editor.project.AndroidExport
import com.pafoid.skate.editor.project.AndroidFormat
import com.pafoid.skate.editor.project.ExportMemory
import com.pafoid.skate.editor.project.ExportSummary
import com.pafoid.skate.editor.project.ExportWizard
import com.pafoid.skate.editor.project.ExportWizard.AndroidReadiness
import com.pafoid.skate.editor.project.ExportWizard.InstallPhase
import com.pafoid.skate.editor.project.ExportWizard.Phase
import com.pafoid.skate.editor.project.KeystorePasswords
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.utils.AssetsPacker
import com.pafoid.skate.engine.utils.BuildMode
import com.pafoid.skate.engine.utils.ExportNotice
import com.pafoid.skate.engine.utils.ExportProgress
import com.pafoid.skate.engine.utils.ExportTarget
import com.pafoid.skate.engine.utils.FfmpegBundle
import com.pafoid.skate.engine.utils.GameJarSearch
import com.pafoid.skate.engine.utils.GameLauncher
import com.pafoid.skate.engine.utils.ProjectExporter
import imgui.ImGui
import imgui.flag.ImGuiInputTextFlags
import imgui.type.ImFloat
import imgui.type.ImInt
import imgui.type.ImString
import java.awt.Desktop
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager

/**
 * File > Export Project: Target, Game (icon, splash, graphics and physics backends, frame cap: the project's own
 * settings, changed through undoable commands), Build (Release/Debug, compression, scenes, output) and a Summary (asset
 * count, estimated size, warnings such as a missing icon or splash), then the export's progress.
 */
class ExportWizardWindow(
    engine: Engine,
    private val projectManager: ProjectManager,
    private val settingsManager: EditorSettingsManager,
) : EditorDialog(NAME, engine.stringManager, 600f, 640f) {

    override val icon: String = Icons.EXPORT
    override val relatedWindows = listOf("window.project_settings")

    private val strings = engine.stringManager
    private val eventSystem = engine.eventSystem
    private val logger = engine.logger
    val wizard = ExportWizard(ExportMemory.inSettings({ settingsManager.editorSettings }, settingsManager::update))
    internal val summary = ExportSummary(
        runAsync = { block -> engine.jobSystem.runAsync { block() } },
        runOnMain = { block -> engine.jobSystem.runOnMain { block() } },
    )
    private val splashSeconds = ImFloat()
    private val pathBuffer = ImString(1024)
    private val customFps = ImInt()
    private val outputInput = ImString(1024)
    private var jarSearch = GameJarSearch(null, emptyList())
    private val gameJar: File? get() = jarSearch.jar
    private val jarInput = ImString(1024)
    private val jarLocator = ExportWizard.gameJarLocator { settingsManager.editorSettings.gameJarPath }
    private val sdkInput = ImString(1024)
    private val storePassword = ImString(PASSWORD_CAPACITY)
    private val keyPassword = ImString(PASSWORD_CAPACITY)
    private var templateSearches = emptyMap<AndroidFormat, GameJarSearch>()
    private val templateSearch: GameJarSearch get() = templateSearches[wizard.androidFormat] ?: GameJarSearch(null, emptyList())
    private var lastFrame = Int.MIN_VALUE

    init {
        eventSystem.subscribe<ProjectEvent.ExportProgressed> { wizard.onProgress(it.progress) }
        eventSystem.subscribe<ProjectEvent.ExportFinished> { wizard.onFinished(it.result) }
        eventSystem.subscribe<ProjectEvent.InstallAndroidFinished> { wizard.onInstallFinished(it.success, it.message) }
    }

    override fun footerButtons(): List<FooterButton> {
        val project = projectManager.currentProject ?: return footer(FooterState.NO_PROJECT)
        val state = when {
            wizard.phase == Phase.EDITING -> FooterState.EDITING
            wizard.isBusy -> FooterState.RUNNING
            else -> FooterState.FINISHED
        }
        val outputDir = wizard.result?.outputDir ?: ProjectExporter.outputDir(project, wizard.options(project))
        return footer(
            state,
            canStart = wizard.canStart(project, gameJar, summary.snapshot?.art, androidReadiness(project)),
            hasOutputFolder = state == FooterState.FINISHED && outputDir.isDirectory,
            onStart = {
                wizard.start()
                EditorViews.project.export(wizard.options(project), typedPasswords(project), wizard.androidFormat)
            },
            onOpenFolder = { openFolder(outputDir) },
            onBack = { wizard.reset(); summary.clear() },
            canInstall = state == FooterState.FINISHED && wizard.canInstall(),
            onInstall = {
                wizard.exportedApk?.let { apk ->
                    wizard.onInstallStarted()
                    EditorViews.project.installAndroid(apk)
                }
            },
        )
    }

    override fun content() {
        val project = projectManager.currentProject
        if (project == null) {
            ImGui.beginChild("##export_no_project", 0f, ImGui.getContentRegionAvailY() - DialogFooter.height())
            EmptyState.noProject(strings)
            ImGui.endChild()
            return
        }
        val frame = ImGui.getFrameCount()
        if (frame > lastFrame + 1) onOpened(project)
        lastFrame = frame

        if (wizard.phase == Phase.EDITING) options(project) else status()
        wizard.remember() // saves the build choices only when they changed
    }

    private fun onOpened(project: Project) {
        wizard.load(project, ProjectExporter(logger).sceneFiles(project, wizard.options(project)))
        outputInput.set(wizard.outputDir.ifBlank { AssetsPacker.defaultOutputDir(project).path })
        wizard.outputDir = outputInput.get()
        jarInput.set(settingsManager.editorSettings.gameJarPath.orEmpty())
        jarSearch = jarLocator.locate()
        sdkInput.set(settingsManager.editorSettings.androidSdkPath.orEmpty())
        templateSearches = AndroidFormat.entries.associateWith(AndroidExport::templateSearch)
    }

    /** Null unless the target is Android: the SDK and template checks only apply there. */
    private fun androidReadiness(project: Project): AndroidReadiness? {
        if (wizard.target != ExportTarget.ANDROID) return null
        val passwords = AndroidExport.keystoreFile(project) == null || storePassword.get().isNotEmpty()
        return AndroidReadiness(AndroidExport.sdkDir(settingsManager.editorSettings.androidSdkPath), templateSearch.jar, passwords)
    }

    private fun typedPasswords(project: Project): KeystorePasswords? {
        if (wizard.target != ExportTarget.ANDROID || AndroidExport.keystoreFile(project) == null) return null
        val store = storePassword.get().toCharArray()
        return KeystorePasswords(store, keyPassword.get().ifEmpty { null }?.toCharArray() ?: store)
    }

    private fun options(project: Project) {
        MImGui.labeledSeparator(strings.getString("lbl.export.target"))
        ExportTarget.entries.forEach { target ->
            val key = "lbl.export.target.${target.name.lowercase()}"
            if (strings.tipped(ImGui.radioButton(strings.label(key), wizard.target == target), key)) {
                wizard.target = target
            }
        }
        if (wizard.target == ExportTarget.WINDOWS) {
            launcherSection()
            gameJarSection()
        }
        if (wizard.target.gameJar != null) {
            if (ImGui.checkbox(strings.label("lbl.export.server"), wizard.server)) wizard.server = !wizard.server
            Tooltips.text(strings.getString("tip.export.server"))
        }
        if (wizard.target == ExportTarget.ANDROID) androidSection(project)

        gameSection(project)
        videoExportOption(project)

        MImGui.labeledSeparator(strings.getString("lbl.export.section.build"))
        MImGui.propertyRow(strings.getString("lbl.export.mode"), strings.getString("lbl.export.mode.tooltip")) {
            BuildMode.entries.forEachIndexed { i, mode ->
                if (i > 0) ImGui.sameLine()
                val key = "lbl.export.mode.${mode.name.lowercase()}"
                if (strings.tipped(ImGui.radioButton(strings.label(key), wizard.mode == mode), key)) wizard.mode = mode
            }
        }
        if (ImGui.checkbox(strings.label("lbl.export.compress"), wizard.compress)) wizard.compress = !wizard.compress
        Tooltips.text(strings.getString("tip.export.compress"))
        if (ImGui.checkbox(strings.label("lbl.export.only_referenced"), wizard.onlyReferenced)) wizard.onlyReferenced = !wizard.onlyReferenced
        Tooltips.text(strings.getString("tip.export.only_referenced"))

        MImGui.labeledSeparator(strings.getString("lbl.export.scenes", wizard.includedSceneCount, wizard.scenes.size))
        sceneList(project)

        MImGui.labeledSeparator(strings.getString("lbl.export.output"))
        val browse = strings.label("btn.export.browse")
        val defaultOutput = strings.label("btn.export.default_output")
        val outputRow = TrailingButtons.begin(browse, defaultOutput)
        if (ImGui.inputText("##export_output", outputInput)) wizard.outputDir = outputInput.get()
        probe("output")
        outputRow.next()
        if (strings.tipped(ImGui.button(browse), "btn.export.browse")) browseForOutput()
        outputRow.next()
        if (strings.tipped(ImGui.button(defaultOutput), "btn.export.default_output")) {
            outputInput.set(AssetsPacker.defaultOutputDir(project).path)
            wizard.outputDir = outputInput.get()
        }

        summarySection(project)

        val issues = wizard.issues(project, gameJar, summary.snapshot?.art, androidReadiness(project))
        if (ExportWizard.Issue.INVALID_OUTPUT in issues) MImGui.errorText(strings.getString("lbl.export.failure.invalid_output"))
        if (ExportWizard.Issue.ICON_UNREADABLE in issues) MImGui.errorText(strings.getString("lbl.export.issue.icon_unreadable"))
        ANDROID_ISSUES.filter { it in issues }.forEach { MImGui.errorText(strings.getString(issueKey(it))) }
    }

    private fun gameSection(project: Project) {
        MImGui.labeledSeparator(strings.getString("lbl.export.section.game"))
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("lbl.export.game_note"))
        ImGui.popTextWrapPos()

        MImGui.propertyRow(strings.getString("lbl.export.icon"), strings.getString("lbl.export.icon.tooltip")) {
            val change = strings.label("btn.export.icon_change")
            val default = strings.label("btn.export.icon_default")
            val row = TrailingButtons.begin(change, default)
            pathField("##export_icon_path", displayPath(project, project.iconPath, "lbl.export.icon.engine_default"), "lbl.export.icon.tooltip")
            row.next()
            if (strings.tipped(ImGui.button(change), "btn.export.icon_change")) {
                chooseImage(project, "dialog.export.select_icon")?.let { edit(ProjectSettingsOps.setIcon, it) }
            }
            row.next()
            if (strings.tipped(ImGui.button(default), "btn.export.icon_default")) {
                edit(ProjectSettingsOps.setIcon, EngineDefaults.Textures.APP_ICON)
            }
        }

        MImGui.propertyRow(strings.getString("lbl.export.splash"), strings.getString("lbl.export.splash.tooltip")) {
            val none = project.splashSeconds <= 0f
            val change = strings.label("btn.export.splash_change")
            val noneLabel = strings.label("btn.export.splash_none")
            val default = strings.label("btn.export.splash_default")
            val row = TrailingButtons.begin(change, noneLabel, default)
            pathField(
                "##export_splash_path",
                if (none) strings.getString("lbl.export.splash.none") else displayPath(project, project.splashPath, "lbl.export.splash.engine_default"),
                "lbl.export.splash.tooltip",
            )
            row.next()
            if (strings.tipped(ImGui.button(change), "btn.export.splash_change")) {
                chooseImage(project, "dialog.export.select_splash")?.let { path ->
                    val seconds = project.splashSeconds.takeIf { it > 0f } ?: Project.DEFAULT_SPLASH_SECONDS
                    edit(ProjectSettingsOps.setSplash, Splash(path, seconds))
                }
            }
            row.next()
            if (strings.tipped(ImGui.button(noneLabel), "btn.export.splash_none")) {
                edit(ProjectSettingsOps.setSplash, Splash(project.splashPath, 0f))
            }
            row.next()
            if (strings.tipped(ImGui.button(default), "btn.export.splash_default")) {
                edit(ProjectSettingsOps.setSplash, Splash("", Project.DEFAULT_SPLASH_SECONDS))
            }
        }
        if (project.splashSeconds > 0f) {
            MImGui.propertyRow(strings.getString("lbl.export.splash_seconds"), strings.getString("lbl.export.splash_seconds.tooltip")) {
                if (!ImGui.isAnyItemActive()) splashSeconds.set(project.splashSeconds)
                ImGui.setNextItemWidth(fit(ImGui.getFontSize() * SLIDER_EMS))
                ImGui.sliderFloat("##export_splash_seconds", splashSeconds.data, 0.5f, Project.MAX_SPLASH_SECONDS, "%.1f s")
                probe("splash_seconds")
                Tooltips.show(strings, "lbl.export.splash_seconds.tooltip")
                if (ImGui.isItemDeactivatedAfterEdit()) {
                    edit(ProjectSettingsOps.setSplash, Splash(project.splashPath, splashSeconds.get()))
                }
            }
        }

        GraphicsBackendField.render(strings, project.graphicsBackend)
            ?.let { edit(ProjectSettingsOps.setGraphicsBackend, it) }

        MImGui.propertyRow(strings.getString("lbl.export.physics_backend"), strings.getString("lbl.export.physics_backend.tooltip")) {
            ImGui.setNextItemWidth(fit(comboWidth(PhysicsBackend.entries.map { strings.getString(physicsKey(it)) })))
            if (ImGui.beginCombo("##export_physics_backend", strings.getString(physicsKey(project.physicsBackend)))) {
                PhysicsBackend.entries.forEach { backend ->
                    if (ImGui.selectable(strings.getString(physicsKey(backend)), backend == project.physicsBackend) && backend != project.physicsBackend) {
                        edit(ProjectSettingsOps.setPhysicsBackend, backend)
                    }
                    Tooltips.show(strings, "lbl.export.physics_backend.tooltip")
                }
                ImGui.endCombo()
            }
            probe("physics_backend")
            Tooltips.show(strings, "lbl.export.physics_backend.tooltip")
        }
        if (project.physicsBackend == PhysicsBackend.JOLT) MImGui.warningText(strings.getString("lbl.export.warning.physics_jolt_fallback"))

        MImGui.propertyRow(strings.getString("lbl.export.target_fps"), strings.getString("lbl.export.target_fps.tooltip")) {
            val custom = !TargetFpsChoices.isPreset(project.targetFps)
            val choices = TargetFpsChoices.PRESETS.map(::fpsLabel) + strings.getString("lbl.export.target_fps.custom")
            ImGui.setNextItemWidth(fit(comboWidth(choices)))
            val shown = if (custom) strings.getString("lbl.export.target_fps.custom") else fpsLabel(project.targetFps)
            if (ImGui.beginCombo("##export_target_fps", shown)) {
                TargetFpsChoices.PRESETS.forEach { fps ->
                    if (ImGui.selectable(fpsLabel(fps), !custom && fps == project.targetFps)) {
                        edit(ProjectSettingsOps.setTargetFps, fps)
                    }
                    Tooltips.show(strings, "lbl.export.target_fps.tooltip")
                }
                if (ImGui.selectable(strings.getString("lbl.export.target_fps.custom"), custom) && !custom) {
                    edit(ProjectSettingsOps.setTargetFps, CUSTOM_FPS_START)
                }
                Tooltips.show(strings, "lbl.export.target_fps.tooltip")
                ImGui.endCombo()
            }
            probe("target_fps")
            Tooltips.show(strings, "lbl.export.target_fps.tooltip")
            if (custom) {
                // Next to the combo when it fits, else on the next line (never cut at 150 % or with wide spacing).
                val width = ImGui.getFontSize() * CUSTOM_FPS_EMS
                val right = ImGui.getWindowContentRegionMaxX() + ImGui.getWindowPosX()
                if (TrailingButtons.fitsOnLine(ImGui.getItemRectMaxX(), width, ImGui.getStyle().itemSpacingX, right)) ImGui.sameLine()
                if (!ImGui.isAnyItemActive()) customFps.set(project.targetFps)
                ImGui.setNextItemWidth(fit(width))
                ImGui.inputInt("##export_custom_fps", customFps)
                probe("custom_fps")
                Tooltips.show(strings, "lbl.export.target_fps.tooltip")
                if (ImGui.isItemDeactivatedAfterEdit()) edit(ProjectSettingsOps.setTargetFps, customFps.get())
            }
        }
    }

    private fun videoExportOption(project: Project) {
        if (FfmpegBundle.platform(wizard.target) == null) return
        IncludeVideoExportCheckbox.render(strings, project)
        probe("include_video")
    }

    private fun summarySection(project: Project) {
        MImGui.labeledSeparator(strings.getString("lbl.export.section.summary"))
        summary.refresh(project, wizard.options(project), gameJar?.takeIf { jarSearch.stale && wizard.target == ExportTarget.WINDOWS })
        val snap = summary.snapshot
        if (snap == null) {
            MImGui.textDisabled(strings.getString("lbl.export.summary.computing"))
            return
        }
        ImGui.text(strings.getString("lbl.export.summary.assets", snap.estimate.assetCount, formatBytes(snap.estimate.bytes, strings)))
        if (summary.computing) {
            ImGui.sameLine()
            MImGui.textDisabled(strings.getString("lbl.export.summary.updating"))
        }
        warningList(snap.warnings, "lbl.export.summary.no_warnings")
    }

    private fun warningList(warnings: List<ExportNotice>, emptyKey: String?) {
        if (warnings.isEmpty()) {
            emptyKey?.let { MImGui.textDisabled(strings.getString(it)) }
            return
        }
        ImGui.pushTextWrapPos(0f)
        warnings.forEach { MImGui.warningText(warningText(strings, it)) }
        ImGui.popTextWrapPos()
    }

    private fun pathField(id: String, text: String, tooltipKey: String) {
        pathBuffer.set(text)
        ImGui.inputText(id, pathBuffer, imgui.flag.ImGuiInputTextFlags.ReadOnly)
        probe(id)
        Tooltips.show(strings, tooltipKey)
    }

    private fun comboWidth(labels: List<String>): Float =
        (labels.maxOfOrNull { ImGui.calcTextSize(it).x } ?: 0f) + ImGui.getStyle().framePaddingX * 2f + ImGui.getFrameHeight()

    private fun fit(width: Float): Float = width.coerceAtMost(ImGui.getContentRegionAvailX()).coerceAtLeast(1f)

    /** Reports the last item's right edge against the clip rectangle (render tests: nothing is cut). */
    private fun probe(name: String) {
        fieldProbe?.invoke(name, ImGui.getItemRectMaxX(), ImGui.getWindowDrawList().clipRectMaxX)
    }

    private fun fpsLabel(fps: Int): String =
        if (fps <= 0) strings.getString("lbl.export.target_fps.uncapped") else strings.getString("lbl.export.target_fps.value", fps)

    private fun displayPath(project: Project, path: String, defaultKey: String): String = when {
        path.isBlank() -> strings.getString(defaultKey)
        EngineDefaults.isReference(path) -> path
        else -> File(path).let { f -> if (f.isAbsolute) f.relativeToOrSelf(project.getProjectDirectory()).invariantSeparatorsPath else path }
    }

    /** A project image picked with the system dialog (absolute path; saved project-relative), or null. */
    private fun chooseImage(project: Project, titleKey: String): String? = try {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        val start = File(project.getProjectDirectory(), "Assets/Textures").takeIf { it.isDirectory } ?: project.getProjectDirectory()
        val chooser = JFileChooser(start)
        chooser.fileSelectionMode = JFileChooser.FILES_ONLY
        chooser.fileFilter = javax.swing.filechooser.FileNameExtensionFilter(strings.getString("dialog.export.images"), "png", "jpg", "jpeg")
        chooser.dialogTitle = strings.getString(titleKey)
        if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.absolutePath else null
    } catch (e: Exception) {
        logger.logEditor("Error choosing an image: ${e.message}", LogLevel.ERROR)
        null
    }

    private fun launcherSection() {
        MImGui.propertyRow(strings.getString("lbl.export.launcher"), strings.getString("lbl.export.launcher.tooltip")) {
            GameLauncher.entries.forEachIndexed { i, launcher ->
                if (i > 0) ImGui.sameLine()
                val key = "lbl.export.launcher.${launcher.name.lowercase()}"
                if (strings.tipped(ImGui.radioButton(strings.label(key), wizard.launcher == launcher), key)) wizard.launcher = launcher
            }
        }
        if (ImGui.checkbox(strings.label("lbl.export.embed_pack"), wizard.embedPack)) wizard.embedPack = !wizard.embedPack
        Tooltips.text(strings.getString("tip.export.embed_pack"))
    }

    private fun gameJarSection() {
        val jar = gameJar
        if (jar != null && jar.isFile) {
            MImGui.textDisabled(strings.getString("lbl.export.jar_found", jar.path))
            if (jarSearch.stale) MImGui.warningText(strings.getString("lbl.export.jar_stale"))
        } else {
            MImGui.errorText(strings.getString("lbl.export.jar_missing", ProjectExporter.searchedList(jarSearch)))
        }
        ImGui.text(strings.getString("lbl.export.jar_override"))
        val jarBrowse = strings.label("btn.export.jar_browse")
        val jarClear = strings.label("btn.export.jar_clear")
        val jarRow = TrailingButtons.begin(jarBrowse, jarClear)
        ImGui.inputText("##export_game_jar", jarInput)
        probe("game_jar")
        if (ImGui.isItemDeactivatedAfterEdit()) setJarOverride(jarInput.get())
        jarRow.next()
        if (strings.tipped(ImGui.button(jarBrowse), "btn.export.jar_browse")) browseForJar()
        jarRow.next()
        if (strings.tipped(ImGui.button(jarClear), "btn.export.jar_clear")) setJarOverride("")
    }

    private fun setJarOverride(path: String) {
        jarInput.set(path)
        settingsManager.updateGameJarPath(path)
        jarSearch = jarLocator.locate()
    }

    private fun browseForJar() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            val chooser = JFileChooser(gameJar?.parentFile)
            chooser.fileSelectionMode = JFileChooser.FILES_AND_DIRECTORIES
            chooser.dialogTitle = strings.getString("dialog.export.select_jar")
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) setJarOverride(chooser.selectedFile.absolutePath)
        } catch (e: Exception) {
            logger.logEditor("Error browsing for the game jar: ${e.message}", LogLevel.ERROR)
        }
    }

    private fun androidSection(project: Project) {
        MImGui.labeledSeparator(strings.getString("lbl.export.android.section"))
        MImGui.propertyRow(strings.getString("lbl.export.android.format"), strings.getString("lbl.export.android.format.tooltip")) {
            AndroidFormat.entries.forEachIndexed { i, format ->
                if (i > 0) ImGui.sameLine()
                val key = formatKey(format)
                if (strings.tipped(ImGui.radioButton(strings.label(key), wizard.androidFormat == format), key)) wizard.androidFormat = format
            }
        }
        val sdk = AndroidExport.sdkDir(settingsManager.editorSettings.androidSdkPath)
        if (sdk != null) {
            MImGui.textDisabled(strings.getString("lbl.export.android.sdk_found", sdk.path))
        } else {
            MImGui.errorText(strings.getString("lbl.export.android.sdk_missing", AndroidExport.sdkSearched(settingsManager.editorSettings.androidSdkPath)))
        }
        ImGui.text(strings.getString("lbl.export.android.sdk"))
        val sdkBrowse = strings.label("btn.export.android.sdk_browse")
        val sdkClear = strings.label("btn.export.android.sdk_clear")
        val sdkRow = TrailingButtons.begin(sdkBrowse, sdkClear)
        ImGui.inputTextWithHint("##export_android_sdk", strings.getString("lbl.export.android.sdk.hint"), sdkInput)
        probe("android_sdk")
        Tooltips.show(strings, "lbl.export.android.sdk.tooltip")
        if (ImGui.isItemDeactivatedAfterEdit()) setSdkPath(sdkInput.get())
        sdkRow.next()
        if (strings.tipped(ImGui.button(sdkBrowse), "btn.export.android.sdk_browse")) browseForSdk()
        sdkRow.next()
        if (strings.tipped(ImGui.button(sdkClear), "btn.export.android.sdk_clear")) setSdkPath("")

        val template = templateSearch.jar
        if (template != null && template.isFile) {
            MImGui.textDisabled(strings.getString("lbl.export.android.template_found", template.path))
        } else {
            MImGui.errorText(strings.getString("lbl.export.android.template_missing", ProjectExporter.searchedList(templateSearch)))
        }

        val settings = project.android
        MImGui.propertyRowReadOnly(
            strings.getString("lbl.export.android.package_id"),
            AndroidExport.packageId(project),
            strings.getString("lbl.export.android.package_id.tooltip"),
        )
        val keystore = AndroidExport.keystoreFile(project)
        MImGui.propertyRowReadOnly(
            strings.getString("lbl.export.android.keystore"),
            keystore?.path ?: strings.getString("lbl.export.android.keystore.debug"),
            strings.getString("lbl.export.android.keystore.tooltip"),
        )
        if (keystore != null) {
            MImGui.propertyRow(strings.getString("lbl.export.android.store_password"), strings.getString("lbl.export.android.store_password.tooltip")) {
                ImGui.setNextItemWidth(-1f)
                ImGui.inputText("##export_android_store_password", storePassword, ImGuiInputTextFlags.Password)
                probe("android_store_password")
            }
            MImGui.propertyRow(strings.getString("lbl.export.android.key_password"), strings.getString("lbl.export.android.key_password.tooltip")) {
                ImGui.setNextItemWidth(-1f)
                ImGui.inputTextWithHint("##export_android_key_password", strings.getString("lbl.export.android.key_password.hint"), keyPassword, ImGuiInputTextFlags.Password)
                probe("android_key_password")
            }
            if (settings.keyAlias.isNotBlank()) MImGui.textDisabled(strings.getString("lbl.export.android.key_alias", settings.keyAlias))
        }
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(strings.getString("lbl.export.android.settings_note"))
        ImGui.popTextWrapPos()
    }

    private fun setSdkPath(path: String) {
        sdkInput.set(path)
        settingsManager.updateAndroidSdkPath(path)
    }

    private fun browseForSdk() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            val chooser = JFileChooser(AndroidExport.sdkDir(settingsManager.editorSettings.androidSdkPath))
            chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            chooser.dialogTitle = strings.getString("dialog.export.select_android_sdk")
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) setSdkPath(chooser.selectedFile.absolutePath)
        } catch (e: Exception) {
            logger.logEditor("Error browsing for the Android SDK: ${e.message}", LogLevel.ERROR)
        }
    }

    private fun sceneList(project: Project) {
        val projectDir = File(project.projectPath).parentFile
        if (wizard.scenes.isEmpty()) {
            MImGui.textDisabled(strings.getString("lbl.export.scenes.none"))
            return
        }
        ImGui.beginChild("##export_scenes", 0f, 140f, true)
        wizard.scenes.forEach { scene ->
            val name = File(scene).relativeToOrSelf(projectDir).path
            val isDefault = wizard.isDefaultScene(scene)
            ImGui.beginDisabled(isDefault)
            if (ImGui.checkbox("$name###export_scene_$scene", wizard.isIncluded(scene))) {
                wizard.setIncluded(scene, !wizard.isIncluded(scene))
            }
            ImGui.endDisabled()
            if (isDefault) {
                ImGui.sameLine()
                MImGui.textDisabled(strings.getString("lbl.export.scenes.default"))
            }
            if (wizard.isTestScene(scene)) {
                ImGui.sameLine()
                MImGui.textDisabled("${Icons.FLASK} ${strings.getString("lbl.export.scenes.test")}")
            }
        }
        ImGui.endChild()
    }

    private fun status() {
        when (wizard.phase) {
            Phase.SAVING -> {
                ImGui.text(strings.getString("lbl.export.saving"))
                ImGui.progressBar(0f, -1f, 0f, "")
            }
            Phase.RUNNING -> wizard.progress?.let { progressView(it) }
            Phase.SUCCEEDED -> {
                val result = wizard.result ?: return
                MImGui.successText(
                    strings.getString("lbl.export.succeeded", result.assetCount, formatBytes(result.packedBytes, strings), result.outputDir.path)
                )
                ImGui.progressBar(1f, -1f, 0f, "100%")
                if (result.serverFiles.isNotEmpty()) {
                    val serverDir = result.serverFiles.first().parentFile.path
                    MImGui.textDisabled(strings.getString("lbl.export.server_written", serverDir))
                }
                wizard.exportedApk?.let { apk ->
                    MImGui.textDisabled(strings.getString("lbl.export.android.apk", apk.path))
                    installStatus()
                }
                wizard.exportedBundle?.let { bundle ->
                    MImGui.textDisabled(strings.getString("lbl.export.android.bundle", bundle.path))
                    projectManager.currentProject?.let { File(bundle.parentFile, AndroidExport.playIconName(it)) }?.takeIf { it.isFile }?.let {
                        MImGui.textDisabled(strings.getString("lbl.export.android.play_icon", it.path))
                    }
                    ImGui.pushTextWrapPos(0f)
                    MImGui.textDisabled(strings.getString("lbl.export.android.bundle_note"))
                    ImGui.popTextWrapPos()
                }
                if (result.warnings.isNotEmpty()) {
                    MImGui.labeledSeparator(strings.getString("lbl.export.warnings"))
                    warningList(result.warnings, null)
                }
            }
            Phase.FAILED -> {
                val result = wizard.result ?: return
                MImGui.errorText(strings.getString("lbl.export.failure.${result.failure?.name?.lowercase()}"))
                result.detail?.let { MImGui.textDisabled(strings.getString(it.key, *result.detailArgs.toTypedArray())) }
            }
            Phase.EDITING -> Unit
        }
    }

    private fun installStatus() {
        when (wizard.installPhase) {
            InstallPhase.IDLE -> Unit
            InstallPhase.RUNNING -> ImGui.text(strings.getString("lbl.export.android.installing"))
            InstallPhase.SUCCEEDED -> MImGui.successText(strings.getString("lbl.export.android.installed", wizard.installMessage))
            InstallPhase.FAILED -> {
                MImGui.errorText(strings.getString("lbl.export.android.install_failed"))
                ImGui.pushTextWrapPos(0f)
                MImGui.textDisabled(wizard.installMessage)
                ImGui.popTextWrapPos()
            }
        }
    }

    private fun progressView(progress: ExportProgress) {
        ImGui.text(strings.getString("lbl.export.step.${progress.step.name.lowercase()}"))
        ImGui.progressBar(progress.overall, -1f, 0f, "${(progress.overall * 100).toInt()}%")
        if (progress.detail.isNotBlank()) MImGui.textDisabled(progress.detail)
    }

    private fun browseForOutput() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
            val chooser = JFileChooser(outputInput.get().takeIf { File(it).isDirectory })
            chooser.fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            chooser.dialogTitle = strings.getString("dialog.export.select_output")
            if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
                outputInput.set(chooser.selectedFile.absolutePath)
                wizard.outputDir = outputInput.get()
            }
        } catch (e: Exception) {
            logger.logEditor("Error browsing for the export folder: ${e.message}", LogLevel.ERROR)
        }
    }

    private fun openFolder(dir: File) {
        try {
            Desktop.getDesktop().open(dir)
        } catch (e: Exception) {
            logger.logEditor("Could not open ${dir.path}: ${e.message}", LogLevel.ERROR)
        }
    }

    enum class FooterState { NO_PROJECT, EDITING, RUNNING, FINISHED }

    companion object {
        const val NAME = "window.export_wizard"

        const val CUSTOM_FPS_START = 90

        const val SLIDER_EMS = 8f
        const val CUSTOM_FPS_EMS = 6f
        private const val PASSWORD_CAPACITY = 256

        private val ANDROID_ISSUES = listOf(
            ExportWizard.Issue.ANDROID_SDK_MISSING,
            ExportWizard.Issue.ANDROID_TEMPLATE_MISSING,
            ExportWizard.Issue.ANDROID_APP_INVALID,
            ExportWizard.Issue.ANDROID_KEY_ALIAS_MISSING,
            ExportWizard.Issue.ANDROID_KEYSTORE_MISSING,
            ExportWizard.Issue.ANDROID_PASSWORD_MISSING,
            ExportWizard.Issue.ANDROID_DEBUG_KEYSTORE,
        )

        fun formatKey(format: AndroidFormat): String = "lbl.export.android.format.${format.name.lowercase()}"

        fun issueKey(issue: ExportWizard.Issue): String = "lbl.export.issue.${issue.name.lowercase()}"

        /** Test hook: (field, its right edge, the clip rectangle's right edge) for every new field drawn. */
        internal var fieldProbe: ((String, Float, Float) -> Unit)? = null

        fun physicsKey(backend: PhysicsBackend): String = "lbl.export.physics.${backend.name.lowercase()}"

        fun warningText(strings: StringManager, notice: ExportNotice): String =
            strings.getString(notice.warning.key, *notice.args.toTypedArray())

        internal fun footer(
            state: FooterState,
            canStart: Boolean = false,
            hasOutputFolder: Boolean = false,
            onStart: () -> Unit = {},
            onOpenFolder: () -> Unit = {},
            onBack: () -> Unit = {},
            canInstall: Boolean = false,
            onInstall: () -> Unit = {},
        ): List<FooterButton> = when (state) {
            FooterState.NO_PROJECT, FooterState.RUNNING -> listOf(FooterButton("btn.close", FooterButton.Role.CANCEL))
            FooterState.EDITING -> listOf(
                FooterButton("btn.cancel", FooterButton.Role.CANCEL),
                FooterButton("btn.export.start", FooterButton.Role.PRIMARY, enabled = canStart, closes = false, onClick = onStart),
            )
            FooterState.FINISHED -> buildList {
                if (canInstall) add(FooterButton("btn.export.install_android", FooterButton.Role.PRIMARY, closes = false, onClick = onInstall))
                if (hasOutputFolder) add(FooterButton("btn.export.open_folder", FooterButton.Role.SECONDARY, closes = false, onClick = onOpenFolder))
                add(FooterButton("btn.export.back", FooterButton.Role.SECONDARY, closes = false, onClick = onBack))
                add(FooterButton("btn.close", FooterButton.Role.CANCEL))
            }
        }

        fun formatBytes(bytes: Long, strings: StringManager): String = when {
            bytes >= 1024L * 1024 -> strings.getString("lbl.export.size.mb", bytes / (1024.0 * 1024))
            bytes >= 1024 -> strings.getString("lbl.export.size.kb", bytes / 1024.0)
            else -> strings.getString("lbl.export.size.bytes", bytes)
        }
    }
}

private fun <A> edit(op: Operation<A>, args: A): OpResult? = EditorViews.project.edit(op, args)
