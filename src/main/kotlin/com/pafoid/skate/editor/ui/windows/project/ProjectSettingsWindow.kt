package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.commands.project.PhysicsRates
import com.pafoid.skate.editor.commands.project.TargetFpsChoices
import com.pafoid.skate.editor.imgui.DialogFooter
import com.pafoid.skate.editor.imgui.EditorDialog
import com.pafoid.skate.editor.imgui.EmptyState
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.GraphicsBackendField
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.textBuffer
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.ProjectSettingsOps
import com.pafoid.skate.editor.operations.ProjectSettingsOps.DisplayMode
import com.pafoid.skate.editor.operations.ProjectSettingsOps.Lod
import com.pafoid.skate.editor.operations.ProjectSettingsOps.Metadata
import com.pafoid.skate.editor.operations.ProjectSettingsOps.Splash
import com.pafoid.skate.editor.project.ProjectSettingsEdits
import com.pafoid.skate.editor.systems.EditorSettingsManager
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.input.DeadZonePanel
import com.pafoid.skate.editor.ui.windows.settings.SettingsCategory
import com.pafoid.skate.editor.ui.windows.settings.SettingsCategoryPanes
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.random.SEED_SYSTEM_PROPERTY
import com.pafoid.skate.engine.ecs.random.newSeed
import com.pafoid.skate.engine.ecs.random.parseSeed
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.SolverIterations
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.settings.GraphicsQuality
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.TextureQuality
import imgui.ImGui
import imgui.flag.ImGuiCol
import imgui.internal.ImGui.beginChild
import imgui.internal.ImGui.button
import imgui.internal.ImGui.combo
import imgui.internal.ImGui.sameLine
import imgui.type.ImInt
import imgui.type.ImString
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class ProjectSettingsWindow(
    engine: Engine,
    private val settingsManager: EditorSettingsManager,
    private val projectManager: ProjectManager,
    undoRedo: UndoRedoManager,
) : EditorDialog("window.project_settings", engine.stringManager, 840f, 760f) {
    private val stringManager: StringManager = engine.stringManager
    private val gameLocale = engine.gameLocale
    private val customFps = ImInt(60)
    private val edits = ProjectSettingsEdits(undoRedo, engine.eventSystem) { gameLocale.store }
    private var closingWithOk = false

    private val deadZonePanel = DeadZonePanel(stringManager, engine.inputProvider) {
        projectManager.currentProject?.gameplaySettings?.inputMappings?.deadZones
    }

    private val collisionLayersPanel =
        CollisionLayersPanel(stringManager) { projectManager.currentProject?.collisionLayers }

    private val pauseMenuOptionsPanel =
        PauseMenuOptionsPanel(stringManager, gameLocale.strings, engine.gameOptions) { gameLocale.store }

    private val networkPanel = NetworkSettingsPanel(stringManager) { projectManager.currentProject?.network }

    private val steamPanel =
        SteamSettingsPanel(stringManager) { projectManager.currentProject?.let { it.steam to it.network } }

    private val onlinePanel = OnlineSettingsPanel(stringManager) { projectManager.currentProject }

    private val androidPanel = AndroidSettingsPanel(stringManager, engine.logger) { projectManager.currentProject }

    private val replayPanel = ReplaySettingsPanel(stringManager) { projectManager.currentProject }

    override val icon: String = Icons.CUBE
    override val relatedWindows = listOf("window.editor_settings", "window.export_wizard")
    override val enterStaysInField: Boolean get() = true

    private val panes = SettingsCategoryPanes(stringManager, initialId = "game") { categories }

    private val categories: List<SettingsCategory> by lazy {
        listOf(
            SettingsCategory("general", "settings.project.metadata", listOf("general", "metadata", "project", "name", "version", "engine", "path", "description", "recent")) { renderGeneral() },
            SettingsCategory("game", "settings.project.game", listOf("game", "language", "locale", "english", "french", "fps", "frame", "splash", "cap", "pause", "menu", "options")) { renderGame() },
            SettingsCategory("physics", "settings.project.physics", listOf("physics", "rate", "fps", "step", "hz", "simulation", "backend", "bullet", "jolt")) { renderPhysics() },
            SettingsCategory("layers", "settings.project.layers", listOf("collision", "layer", "layers", "mask", "matrix", "physics", "couche", "couches")) { collisionLayersPanel.render() },
            SettingsCategory("graphics", "settings.project.graphics", listOf("graphics", "backend", "vulkan", "opengl", "render", "export")) { renderGraphics() },
            SettingsCategory("random", "settings.project.random", listOf("random", "seed", "rng", "deterministic", "procedural")) { renderRandom() },
            SettingsCategory("replay", "settings.project.replay", REPLAY_SEARCH_TERMS) { replayPanel.render() },
            SettingsCategory("network", "settings.project.network", listOf("network", "multiplayer", "netcode", "tick", "snapshot", "interpolation", "players", "lag", "prediction", "réseau", "joueurs")) { networkPanel.render() },
            SettingsCategory("steam", "settings.project.steam", listOf("steam", "steamworks", "app", "appid", "achievement", "achievements", "succès", "platform", "plateforme")) { steamPanel.render() },
            SettingsCategory("online", "settings.project.online", ONLINE_SEARCH_TERMS) { onlinePanel.render() },
            SettingsCategory("android", "settings.project.android", listOf("android", "apk", "package", "keystore", "signing", "alias", "mobile", "phone", "téléphone", "signature")) { androidPanel.render() },
            SettingsCategory("input", "settings.project.input", listOf("input", "gamepad", "dead", "zone", "deadzone", "stick", "trigger", "threshold")) { renderInput() },
        )
    }

    override fun footerButtons(): List<FooterButton> =
        if (!projectManager.hasProject()) {
            listOf(FooterButton("btn.close", FooterButton.Role.CANCEL))
        } else {
            listOf(
                FooterButton("btn.cancel", FooterButton.Role.CANCEL),
                FooterButton("btn.apply", FooterButton.Role.APPLY, enabled = edits.hasChanges, closes = false) {
                    save()
                },
                FooterButton("btn.ok", FooterButton.Role.PRIMARY) {
                    save()
                    closingWithOk = true
                },
            )
        }

    private fun save() {
        edits.keep()
        EditorViews.project.save()
    }

    override fun onClosed() {
        if (!closingWithOk) restoreValues()
        closingWithOk = false
    }

    private fun restoreValues() {
        deadZonePanel.cancelEdit()
        onlinePanel.discardDraft()
        edits.cancel()
    }

    override fun content() {
        if (!projectManager.hasProject()) {
            ImGui.beginChild("##no_project", 0f, ImGui.getContentRegionAvailY() - DialogFooter.height())
            EmptyState.noProject(stringManager)
            ImGui.endChild()
            return
        }
        edits.record { panes.render(DialogFooter.height()) }
    }

    private fun renderInput() = deadZonePanel.render()

    private fun renderDefaultScene() {
        val project = projectManager.currentProject ?: return
        val scenes = project.scenesPath
        if (scenes.isEmpty()) return
        val names = scenes.map { File(it).nameWithoutExtension }.toTypedArray()
        val current = ImInt(ProjectSettingsChoices.sceneIndex(scenes, project.defaultScene).coerceAtLeast(0))
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.default_scene"),
            helpTooltip = stringManager.getString("settings.project.default_scene.desc"),
        ) {
            if (ImGui.combo("##default_scene", current, names, names.size)) {
                edit(ProjectSettingsOps.setDefaultScene, scenes[current.get()])
            }
        }
    }

    private fun renderGame() {
        val labels = ProjectSettingsChoices.LANGUAGES.map { stringManager.getString(it.second) }.toTypedArray()
        val current = ImInt(ProjectSettingsChoices.languageIndex(gameLocale.strings.locale))
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.game.language"),
            helpTooltip = stringManager.getString("settings.project.game.language.desc"),
        ) {
            if (ImGui.combo("##game_language", current, labels, labels.size)) {
                edit(ProjectSettingsOps.setGameLanguage, ProjectSettingsChoices.LANGUAGES[current.get()].first)
            }
        }
        val project = projectManager.currentProject ?: return
        renderTargetFps(project)
        renderSplash(project)
        ImGui.spacing()
        pauseMenuOptionsPanel.render()
    }

    private fun fpsLabel(fps: Int): String =
        if (fps <= 0) stringManager.getString("lbl.export.target_fps.uncapped") else stringManager.getString("lbl.export.target_fps.value", fps)

    private fun renderTargetFps(project: Project) {
        val tooltip = stringManager.getString("lbl.export.target_fps.tooltip")
        MImGui.helpedRow(stringManager.getString("lbl.export.target_fps"), tooltip, key = "lbl.export.target_fps") {
            val custom = !TargetFpsChoices.isPreset(project.targetFps)
            val shown = if (custom) stringManager.getString("lbl.export.target_fps.custom") else fpsLabel(project.targetFps)
            UiProbe.rowValue(shown)
            if (ImGui.beginCombo("##project_target_fps", shown)) {
                TargetFpsChoices.PRESETS.forEach { fps ->
                    if (MImGui.comboItem(fpsLabel(fps), !custom && fps == project.targetFps)) {
                        edit(ProjectSettingsOps.setTargetFps, fps)
                    }
                }
                if (MImGui.comboItem(stringManager.getString("lbl.export.target_fps.custom"), custom) && !custom) {
                    edit(ProjectSettingsOps.setTargetFps, ExportWizardWindow.CUSTOM_FPS_START)
                }
                ImGui.endCombo()
            }
            if (custom) {
                ImGui.sameLine()
                if (!ImGui.isAnyItemActive()) customFps.set(project.targetFps)
                ImGui.setNextItemWidth(120f)
                ImGui.inputInt("##project_custom_fps", customFps)
                if (ImGui.isItemDeactivatedAfterEdit()) edit(ProjectSettingsOps.setTargetFps, customFps.get())
            }
        }
    }

    private fun renderSplash(project: Project) {
        val change = stringManager.label("btn.export.splash_change")
        val default = stringManager.label("btn.export.splash_default")
        MImGui.helpedRow(stringManager.getString("lbl.export.splash"), stringManager.getString("lbl.export.splash.tooltip")) {
            val shown = project.splashPath.ifBlank { stringManager.getString("lbl.export.splash.engine_default") }
            ImGui.textDisabled(shown)
            if (stringManager.tipped(ImGui.button(change), "btn.export.splash_change")) {
                val chooser = javax.swing.JFileChooser()
                if (chooser.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) {
                    val seconds = project.splashSeconds.takeIf { it > 0f } ?: Project.DEFAULT_SPLASH_SECONDS
                    edit(ProjectSettingsOps.setSplash, Splash(chooser.selectedFile.absolutePath, seconds))
                }
            }
            ImGui.sameLine()
            if (stringManager.tipped(ImGui.button(default), "btn.export.splash_default")) {
                edit(ProjectSettingsOps.setSplash, Splash("", Project.DEFAULT_SPLASH_SECONDS))
            }
        }
    }

    private fun renderPhysics() {
        val project = projectManager.currentProject ?: return
        val rates = PhysicsRates.CHOICES
        val labels = rates.map { stringManager.getString("settings.project.physics.rate_value", it) }.toTypedArray()
        val current = ImInt(ProjectSettingsChoices.rateIndex(project.physicsFPS))
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.gameplay.physics_fps"),
            helpTooltip = stringManager.getString("settings.project.gameplay.physics_fps.desc"),
        ) {
            if (ImGui.combo("##physics_rate", current, labels, labels.size)) {
                edit(ProjectSettingsOps.setPhysicsRate, rates[current.get()])
            }
        }
        MImGui.helpedRow(
            stringManager.getString("lbl.export.physics_backend"),
            stringManager.getString("lbl.export.physics_backend.tooltip"),
        ) {
            if (ImGui.beginCombo("##project_physics_backend", stringManager.getString(ExportWizardWindow.physicsKey(project.physicsBackend)))) {
                PhysicsBackend.entries.forEach { backend ->
                    if (ImGui.selectable(stringManager.getString(ExportWizardWindow.physicsKey(backend)), backend == project.physicsBackend)) {
                        edit(ProjectSettingsOps.setPhysicsBackend, backend)
                    }
                }
                ImGui.endCombo()
            }
        }
        if (project.physicsBackend == PhysicsBackend.JOLT) MImGui.warningText(stringManager.getString("lbl.export.warning.physics_jolt_fallback"))
        renderSolverIterations(project)
    }

    private val solverIterations = IntArray(1)
    private var editingSolverIterations = false

    private fun renderSolverIterations(project: Project) {
        if (!editingSolverIterations) solverIterations[0] = project.physicsSolverIterations
        MImGui.helpedRow(
            stringManager.getString("settings.project.physics.solver_iterations"),
            stringManager.getString("settings.project.physics.solver_iterations.desc"),
        ) {
            ImGui.sliderInt(
                "##physics_solver_iterations", solverIterations,
                SolverIterations.MIN, SolverIterations.MAX,
            )
            editingSolverIterations = ImGui.isItemActive()
            if (ImGui.isItemDeactivatedAfterEdit()) {
                edit(ProjectSettingsOps.setSolverIterations, solverIterations[0])
            }
        }
        if (project.physicsBackend == PhysicsBackend.SIMPLE) {
            MImGui.textDisabled(stringManager.getString("settings.project.physics.solver_iterations.simple"))
        }
    }

    private fun renderGraphics() {
        val project = projectManager.currentProject ?: return
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(stringManager.getString("settings.project.graphics.description"))
        ImGui.popTextWrapPos()
        ImGui.spacing()
        GraphicsBackendField.renderRow(stringManager, project.graphicsBackend) {
            edit(ProjectSettingsOps.setGraphicsBackend, it)
        }

        ImGui.spacing()
        ImGui.separator()
        ImGui.spacing()

        val presetLabels = GraphicsQuality.entries.map {
            stringManager.getString("settings.graphics.quality.${it.name.lowercase()}")
        }.toTypedArray()
        val presetIdx = GraphicsQuality.entries.indexOf(project.graphicsQuality).coerceAtLeast(0)
        val presetSel = ImInt(presetIdx)
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.graphics.quality_preset"),
            helpTooltip = stringManager.getString("settings.project.graphics.quality_preset.desc"),
            onReset = { edit(ProjectSettingsOps.setGraphicsQuality, GraphicsQuality.HIGH) }
        ) {
            if (combo("##quality_preset", presetSel, presetLabels, presetLabels.size)) {
                edit(ProjectSettingsOps.setGraphicsQuality, GraphicsQuality.entries[presetSel.get()])
            }
        }

        val msaaOptions = listOf(null, 0, 2, 4, 8)
        val msaaLabels = msaaOptions.map { samples ->
            if (samples == null) {
                val current = msaaLabel(GraphicsSettings.msaaDefault(project.graphicsQuality))
                stringManager.getString("settings.project.graphics.msaa_samples.from_quality", current)
            } else {
                msaaLabel(samples)
            }
        }.toTypedArray()
        val msaaSel = ImInt(msaaOptions.indexOf(project.msaaSamples?.let { if (it == 1) 0 else it }).coerceAtLeast(0))
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.graphics.msaa_samples"),
            helpTooltip = stringManager.getString("settings.project.graphics.msaa_samples.desc"),
            onReset = { edit(ProjectSettingsOps.setMsaaSamples, null) }
        ) {
            if (combo("##msaa_samples", msaaSel, msaaLabels, msaaLabels.size)) {
                edit(ProjectSettingsOps.setMsaaSamples, msaaOptions[msaaSel.get()])
            }
        }

        val texLabels = TextureQuality.entries.map {
            stringManager.getString("settings.graphics.texture_quality.${it.name.lowercase()}")
        }.toTypedArray()
        val texIdx = TextureQuality.entries.indexOf(project.textureQuality).coerceAtLeast(0)
        val texSel = ImInt(texIdx)
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.graphics.texture_quality"),
            helpTooltip = stringManager.getString("settings.project.graphics.texture_quality.desc"),
            onReset = { edit(ProjectSettingsOps.setTextureQuality, TextureQuality.HIGH) }
        ) {
            if (combo("##texture_quality", texSel, texLabels, texLabels.size)) {
                edit(ProjectSettingsOps.setTextureQuality, TextureQuality.entries[texSel.get()])
            }
        }

        val shadowLabels = ShadowQuality.entries.map { stringManager.getString("settings.graphics.shadow_quality.${it.name.lowercase()}") }.toTypedArray()
        val shadowSel = ImInt(project.shadowQuality.ordinal)
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.graphics.shadow_quality"),
            helpTooltip = stringManager.getString("settings.project.graphics.shadow_quality.desc"),
            onReset = { edit(ProjectSettingsOps.setShadowQuality, ShadowQuality.MEDIUM) }
        ) {
            if (combo("##shadow_quality", shadowSel, shadowLabels, shadowLabels.size)) {
                edit(ProjectSettingsOps.setShadowQuality, ShadowQuality.entries[shadowSel.get()])
            }
        }

        renderLod(project)

        ImGui.spacing()
        ImGui.separator()
        ImGui.spacing()

        val switchLabels = arrayOf(
            stringManager.getString("settings.project.display.off"),
            stringManager.getString("settings.project.display.on"),
        )
        val fullscreenIdx = if (project.fullscreen) 1 else 0
        val fullscreenSel = ImInt(fullscreenIdx)
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.display.fullscreen"),
            helpTooltip = stringManager.getString("settings.project.display.fullscreen.desc")
        ) {
            if (combo("##fullscreen", fullscreenSel, switchLabels, switchLabels.size)) {
                edit(ProjectSettingsOps.setDisplay, DisplayMode(fullscreen = fullscreenSel.get() == 1, vsync = null))
            }
        }

        ImGui.spacing()

        val vsyncIdx = if (project.vsync) 1 else 0
        val vsyncSel = ImInt(vsyncIdx)
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.display.vsync"),
            helpTooltip = stringManager.getString("settings.project.display.vsync.desc")
        ) {
            if (combo("##vsync", vsyncSel, switchLabels, switchLabels.size)) {
                edit(ProjectSettingsOps.setDisplay, DisplayMode(fullscreen = null, vsync = vsyncSel.get() == 1))
            }
        }
    }

    private fun msaaLabel(samples: Int): String =
        if (samples == 0) stringManager.getString("settings.graphics.msaa.off") else "$samples×"

    private val lodScaleDrag = floatArrayOf(1f)
    private val lodBiasDrag = intArrayOf(0)

    private fun renderLod(project: Project) {
        val tier = GraphicsSettings.lodDefaults(project.graphicsQuality)
        val fromQuality = stringManager.getString("settings.project.graphics.lod.from_quality")
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.graphics.lod_error_scale"),
            helpTooltip = stringManager.getString("settings.project.graphics.lod_error_scale.desc"),
            onReset = { edit(ProjectSettingsOps.setLod, Lod(null, project.lodBias)) },
        ) {
            if (!lodScaleActive) lodScaleDrag[0] = project.lodErrorScale ?: tier.pixelErrorScale
            val format = if (project.lodErrorScale == null) "%.2f  ($fromQuality)" else "%.2f"
            ImGui.dragFloat("##lod_error_scale", lodScaleDrag, 0.01f, LodSettings.MIN_SCALE, LodSettings.MAX_SCALE, format)
            lodScaleActive = ImGui.isItemActive()
            if (ImGui.isItemDeactivatedAfterEdit()) {
                edit(ProjectSettingsOps.setLod, Lod(lodScaleDrag[0], project.lodBias))
            }
        }
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.graphics.lod_bias"),
            helpTooltip = stringManager.getString("settings.project.graphics.lod_bias.desc"),
            onReset = { edit(ProjectSettingsOps.setLod, Lod(project.lodErrorScale, null)) },
        ) {
            if (!lodBiasActive) lodBiasDrag[0] = project.lodBias ?: tier.bias
            val format = if (project.lodBias == null) "%+d  ($fromQuality)" else "%+d"
            ImGui.dragInt("##lod_bias", lodBiasDrag, 0.05f, GraphicsSettings.MIN_LOD_BIAS, GraphicsSettings.MAX_LOD_BIAS, format)
            lodBiasActive = ImGui.isItemActive()
            if (ImGui.isItemDeactivatedAfterEdit()) {
                edit(ProjectSettingsOps.setLod, Lod(project.lodErrorScale, lodBiasDrag[0]))
            }
        }
    }

    private var lodScaleActive = false
    private var lodBiasActive = false

    private val seedBuffer = textBuffer()

    private fun renderRandom() {
        val project = projectManager.currentProject ?: return
        ImGui.pushTextWrapPos(0f)
        ImGui.pushTextWrapPos(0f)
        MImGui.textDisabled(stringManager.getString("settings.project.random.description"))
        ImGui.popTextWrapPos()
        ImGui.popTextWrapPos()
        ImGui.spacing()
        val shown = project.randomSeed.toString()
        if (!ImGui.isAnyItemActive() && seedBuffer.get() != shown) seedBuffer.set(shown)
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.random.seed"),
            helpTooltip = stringManager.getString("settings.project.random.seed.tooltip"),
        ) {
            val randomize = stringManager.getString("settings.project.random.randomize")
            val style = ImGui.getStyle()
            val layout = SeedRowLayout.compute(
                available = ImGui.getContentRegionAvailX(),
                buttonWidth = ImGui.calcTextSize(randomize).x + style.framePaddingX * 2,
                spacing = style.itemSpacingX,
            )
            ImGui.setNextItemWidth(layout.fieldWidth)
            ImGui.inputText("##seed", seedBuffer)
            Tooltips.show(stringManager, "settings.project.random.seed.tooltip")
            if (ImGui.isItemDeactivatedAfterEdit()) {
                val parsed = parseSeed(seedBuffer.get())
                if (parsed != null) edit(ProjectSettingsOps.setRandomSeed, parsed) else seedBuffer.set(shown)
            }
            if (layout.buttonOnSameLine) sameLine()
            if (stringManager.tipped(button(randomize), "settings.project.random.randomize")) {
                edit(ProjectSettingsOps.setRandomSeed, newSeed())
            }
        }
        parseSeed(System.getProperty(SEED_SYSTEM_PROPERTY))?.let {
            ImGui.pushTextWrapPos(0f)
            MImGui.warningText(stringManager.getString("settings.project.random.overridden", it.toString()))
            ImGui.popTextWrapPos()
        }
    }

    private val nameBuffer = textBuffer()
    private val versionBuffer = textBuffer()
    private val descriptionBuffer = textBuffer()

    private fun metadataField(key: String, current: String, buffer: ImString) {
        if (!ImGui.isAnyItemActive() && buffer.get() != current) buffer.set(current)
        MImGui.helpedRow(
            label = stringManager.getString("settings.project.$key"),
            helpTooltip = stringManager.getString("settings.project.$key.tooltip"),
        ) {
            ImGui.setNextItemWidth(-1f)
            ImGui.inputText("##project_$key", buffer)
            if (ImGui.isItemDeactivatedAfterEdit()) {
                val project = projectManager.currentProject ?: return@helpedRow
                val name = nameBuffer.get().trim().ifEmpty { project.name }
                val version = versionBuffer.get()
                edit(ProjectSettingsOps.setMetadata, Metadata(name, version, descriptionBuffer.get()))
            }
        }
    }

    private fun renderGeneral() {
        val project = projectManager.currentProject ?: return
        metadataField("name", project.name, nameBuffer)
        metadataField("version", project.version, versionBuffer)
        MImGui.propertyRowReadOnly(stringManager.getString("settings.project.path"), truncatePath(project.projectPath))
        metadataField("description", project.description, descriptionBuffer)
        renderDefaultScene()

        ImGui.spacing()
        ImGui.text(stringManager.getString("settings.project.recent_projects"))
        ImGui.separator()
        val recent = settingsManager.recentProjects
        if (recent.isEmpty()) {
            MImGui.textDisabled(stringManager.getString("settings.project.recent_projects.none"))
            return
        }
        if (ImGui.beginTable("##recent_projects_table", 3)) {
            ImGui.tableSetupColumn(stringManager.getString("settings.project.recent_projects.table.name"))
            ImGui.tableSetupColumn(stringManager.getString("settings.project.recent_projects.table.path"))
            ImGui.tableSetupColumn(stringManager.getString("settings.project.recent_projects.table.last_opened"))
            ImGui.tableHeadersRow()
            for (p in recent) {
                ImGui.tableNextRow()
                ImGui.tableSetColumnIndex(0)
                ImGui.text(p.name)
                ImGui.tableSetColumnIndex(1)
                ImGui.text(truncatePath(p.projectPath))
                ImGui.tableSetColumnIndex(2)
                if (File(p.projectPath).exists()) {
                    ImGui.text(getLastOpenedString(p.lastOpenedDate))
                } else {
                    ImGui.pushStyleColor(ImGuiCol.Text, 0.83f, 0.13f, 0.17f, 1f)
                    ImGui.text(stringManager.getString("settings.project.recent_projects.table.not_found"))
                    ImGui.popStyleColor()
                }
            }
            ImGui.endTable()
        }
    }

    fun getLastOpenedString(lastOpened: Long): String {
        val instant = Instant.ofEpochMilli(lastOpened)
        val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())
        return formatter.format(instant)
    }

    private fun truncatePath(path: String) = if (path.length > 40) "\u2026${path.takeLast(37)}" else path

}

private val REPLAY_SEARCH_TERMS = listOf(
    "replay", "record", "buffer", "video", "export", "preset", "hud", "ffmpeg", "folder", "mp4",
    "enregistrement", "vidéo", "dossier",
)

private val ONLINE_SEARCH_TERMS = listOf(
    "online", "service", "server", "url", "leaderboard", "leaderboards", "board", "boards", "score", "scores",
    "classement", "serveur", "en ligne",
)

private fun <A> edit(op: Operation<A>, args: A): OpResult? = EditorViews.project.edit(op, args)
