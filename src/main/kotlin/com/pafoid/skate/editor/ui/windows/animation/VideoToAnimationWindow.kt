package com.pafoid.skate.editor.ui.windows.animation

import com.pafoid.skate.editor.Editor
import com.pafoid.skate.editor.animation.mocap.MocapPhase
import com.pafoid.skate.editor.animation.mocap.SetupCheck
import com.pafoid.skate.editor.animation.mocap.SetupHint
import com.pafoid.skate.editor.animation.mocap.TargetRig
import com.pafoid.skate.editor.animation.mocap.VideoPlayer
import com.pafoid.skate.editor.animation.mocap.VideoToAnimationController
import com.pafoid.skate.editor.animation.mocap.VideoToAnimationWiring
import com.pafoid.skate.editor.imgui.EditorWindow
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.TrailingButtons
import com.pafoid.skate.editor.imgui.WindowKeys
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.editor.imgui.tippedWith
import com.pafoid.skate.editor.systems.ProjectManager
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.editor.ui.windows.assetBrowser.TextureThumbnail
import com.pafoid.skate.editor.ui.windows.assetBrowser.ThumbnailPixels
import com.pafoid.skate.editor.ui.windows.assetBrowser.ThumbnailScaler
import com.pafoid.skate.engine.animation.mocap.PoseLandmark
import com.pafoid.skate.engine.animation.mocap.Smoothing
import com.pafoid.skate.engine.assets.loaders.TextureLoader
import com.pafoid.skate.engine.core.Engine
import imgui.ImGui
import imgui.flag.ImGuiFocusedFlags
import imgui.flag.ImGuiKey
import imgui.flag.ImGuiWindowFlags
import imgui.type.ImInt
import imgui.type.ImString
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.tinyfd.TinyFileDialogs
import java.io.File

class VideoToAnimationWindow(
    private val engine: Engine,
    editor: Editor,
    private val projectManager: ProjectManager,
    private val controller: VideoToAnimationController = VideoToAnimationWiring.create(engine, editor, projectManager),
) : EditorWindow("window.video_to_animation") {

    override val icon: String get() = Icons.FILM

    private val strings = engine.stringManager
    private val settingsManager = editor.settingsManager
    private val pythonPath = ImString(512)
    private val modelPath = ImString(1024)
    private var thumbnail: TextureThumbnail? = null
    private var thumbnailFile: File? = null
    private var settingsLoaded = false
    private var setupChecked = false

    internal var uploadPreview: (File) -> TextureThumbnail = { ThumbnailScaler.upload(decode(it)) }

    override fun imgui() {
        if (beginWindow(strings)) {
            header(strings)
            if (ImGui.beginChild(BODY_ID, 0f, 0f, false, ImGuiWindowFlags.HorizontalScrollbar)) body()
            ImGui.endChild()
        }
        ImGui.end()
    }

    private fun body() {
        setupStatus()
        ImGui.separator()
        if (projectManager.getProjectDirectory() == null) {
            MImGui.textDisabled(strings.getString("lbl.mocap.no_project"))
        } else {
            videoStep()
            ImGui.separator()
            optionsStep()
            ImGui.separator()
            createStep()
            ImGui.separator()
            if (strings.tipped(ImGui.button(strings.getString("btn.mocap.import")), "btn.mocap.import")) pickImportFile()?.let(controller::importFile)
        }
        setupSection()
    }

    override fun onClosed() {
        thumbnail?.texture?.close()
        thumbnail = null
        thumbnailFile = null
        setupChecked = false
    }

    private fun videoStep() {
        if (strings.tipped(ImGui.button(strings.getString("btn.mocap.choose_video")), "btn.mocap.choose_video") && !controller.busy) {
            pickVideo()?.let(controller::selectVideo)
        }
        ImGui.sameLine()
        val video = controller.video
        if (video == null) MImGui.textDisabled(strings.getString("lbl.mocap.no_video")) else ImGui.text(video.name)
        if (controller.phase == MocapPhase.PROBING) MImGui.textDisabled(strings.getString("lbl.mocap.probing"))
        controller.info?.let { info ->
            MImGui.textDisabled(strings.getString("lbl.mocap.video_info", info.width, info.height, info.fps, info.duration))
            controller.tick(ImGui.getIO().deltaTime)
            preview(controller.previewImage() ?: info.thumbnail, info.width, info.height)
            controller.player?.let { playback(it) }
        }
    }

    private fun preview(file: File?, width: Int, height: Int) {
        val tex = thumbnailFor(file) ?: return
        val w = ImGui.getContentRegionAvailX().coerceAtMost(PREVIEW_WIDTH)
        val aspect = if (width > 0 && height > 0) height.toFloat() / width else tex.height.toFloat() / tex.width
        val h = w * aspect
        ImGui.image(tex.texId, w, h, 0f, 0f, 1f, 1f)
        val x0 = ImGui.getItemRectMinX()
        val y0 = ImGui.getItemRectMinY()
        val frame = controller.player?.frame ?: return
        val index = controller.landmarkIndexFor(frame) ?: return
        val points = controller.landmarks?.frames?.get(index)?.image ?: return
        val draw = ImGui.getWindowDrawList()
        val color = ImGui.getColorU32(0.2f, 1f, 0.4f, 1f)
        for ((a, b) in PoseLandmark.SKELETON_LINES) {
            draw.addLine(x0 + points[a * 2] * w, y0 + points[a * 2 + 1] * h, x0 + points[b * 2] * w, y0 + points[b * 2 + 1] * h, color, 2f)
        }
    }

    private fun playback(player: VideoPlayer) {
        val busy = controller.busy
        if (strings.tippedWith(ImGui.button(Icons.ARROW_LEFT), "btn.mocap.prev_frame")) player.step(-1)
        ImGui.sameLine()
        ImGui.beginDisabled(busy)
        if (strings.tippedWith(ImGui.button(if (player.playing) Icons.PAUSE else Icons.PLAY), "btn.mocap.play")) player.togglePlay()
        ImGui.endDisabled()
        ImGui.sameLine()
        if (strings.tippedWith(ImGui.button(Icons.ARROW_RIGHT), "btn.mocap.next_frame")) player.step(1)
        ImGui.sameLine()
        ImGui.text(strings.getString("lbl.mocap.frame", player.frame, player.frameCount - 1, player.time))
        controller.previewProgress?.let { ImGui.sameLine(); MImGui.textDisabled(strings.getString("lbl.mocap.preview_loading", (it * 100).toInt())) }

        val w = ImGui.getContentRegionAvailX().coerceAtMost(PREVIEW_WIDTH)
        val x0 = ImGui.getCursorScreenPosX()
        val y0 = ImGui.getCursorScreenPosY()
        val h = 18f
        ImGui.invisibleButton("##mocap_scrub", w, h)
        Tooltips.text(strings.getString("lbl.mocap.preview_frame.tooltip"))
        val last = (player.frameCount - 1).coerceAtLeast(1)
        fun xOf(frame: Int) = x0 + w * frame / last
        if (ImGui.isItemActive()) {
            player.pause()
            player.seek(Math.round((ImGui.getMousePosX() - x0) / w * last))
        }
        val draw = ImGui.getWindowDrawList()
        draw.addRectFilled(x0, y0 + 4f, x0 + w, y0 + h - 4f, ImGui.getColorU32(0.25f, 0.25f, 0.28f, 1f))
        draw.addRectFilled(xOf(player.inFrame), y0 + 2f, xOf(player.outFrame), y0 + h - 2f, ImGui.getColorU32(0.3f, 0.6f, 0.95f, 0.8f))
        draw.addLine(xOf(player.frame), y0, xOf(player.frame), y0 + h, ImGui.getColorU32(1f, 0.3f, 0.3f, 1f), 2f)

        if (strings.tipped(ImGui.button(strings.getString("btn.mocap.mark_in")), "btn.mocap.mark_in")) player.markIn()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.getString("btn.mocap.mark_out")), "btn.mocap.mark_out")) player.markOut()
        ImGui.sameLine()
        ImGui.beginDisabled(!player.trimmed)
        if (strings.tipped(ImGui.button(strings.getString("btn.mocap.clear_range")), "btn.mocap.clear_range")) player.clearRange()
        ImGui.endDisabled()
        ImGui.sameLine()
        ImGui.text(strings.getString("lbl.mocap.range", player.inFrame, player.outFrame, player.rangeSeconds))

        if (ImGui.isWindowFocused(ImGuiFocusedFlags.RootAndChildWindows) && !ImGui.getIO().wantTextInput) {
            when {
                !busy && WindowKeys.pressed(ImGuiKey.Space) -> player.togglePlay()
                WindowKeys.pressed(ImGuiKey.LeftArrow) -> player.step(-1)
                WindowKeys.pressed(ImGuiKey.RightArrow) -> player.step(1)
                WindowKeys.pressed(ImGuiKey.I) -> player.markIn()
                WindowKeys.pressed(ImGuiKey.O) -> player.markOut()
            }
        }
    }

    private fun optionsStep() {
        val key = "lbl.mocap.options"
        if (!MImGui.collapsingHeader(key, strings.label(key))) return
        var o = controller.options
        val targets = TargetRig.entries
        val targetKeys = mapOf(
            TargetRig.JIMBO to "lbl.mocap.target.jimbo",
            TargetRig.SELECTED to "lbl.mocap.target.selected",
        )
        labelled("lbl.mocap.target") {
            if (ImGui.beginCombo("##target", strings.getString(targetKeys.getValue(o.target)))) {
                for (t in targets) if (ImGui.selectable(strings.getString(targetKeys.getValue(t)), t == o.target)) o = o.copy(target = t)
                ImGui.endCombo()
            }
            tooltip("lbl.mocap.target")
        }
        val smoothing = ImInt(o.smoothing.ordinal)
        val smoothingNames = Smoothing.entries.map { strings.getString("lbl.mocap.smoothing.${it.name.lowercase()}") }.toTypedArray()
        labelled("lbl.mocap.smoothing") {
            if (ImGui.combo("##smoothing", smoothing, smoothingNames)) {
                o = o.copy(smoothing = Smoothing.entries[smoothing.get()])
            }
            tooltip("lbl.mocap.smoothing")
        }
        if (ImGui.checkbox(strings.label("lbl.mocap.root_motion"), o.rootMotion)) o = o.copy(rootMotion = !o.rootMotion)
        tooltip("lbl.mocap.root_motion")
        if (o.rootMotion) {
            if (ImGui.checkbox(strings.label("lbl.mocap.foot_lock"), o.footLock)) o = o.copy(footLock = !o.footLock)
            tooltip("lbl.mocap.foot_lock")
        }
        controller.options = o
    }

    private fun createStep() {
        when (controller.phase) {
            MocapPhase.DOWNLOADING_MODEL, MocapPhase.EXTRACTING, MocapPhase.SOLVING -> {
                val percent = (controller.progress * 100).toInt()
                val label = when (controller.phase) {
                    MocapPhase.SOLVING -> strings.getString("lbl.mocap.solving")
                    MocapPhase.DOWNLOADING_MODEL -> strings.getString("lbl.mocap.downloading_model", percent)
                    else -> strings.getString("lbl.mocap.extracting", percent)
                }
                ImGui.progressBar(controller.progress, ImGui.getContentRegionAvailX().coerceAtMost(420f), 0f, label)
                if (controller.phase != MocapPhase.SOLVING && strings.tipped(ImGui.button(strings.getString("btn.mocap.cancel")), "btn.mocap.cancel")) controller.cancel()
                return
            }
            else -> Unit
        }
        ImGui.beginDisabled(!controller.canCreate)
        if (strings.tipped(ImGui.button(strings.getString("btn.mocap.create"), 220f, 0f), "btn.mocap.create")) controller.create()
        ImGui.endDisabled()

        controller.result?.takeIf { controller.phase == MocapPhase.DONE }?.let { file ->
            MImGui.successText(strings.getString("lbl.mocap.done", file.name))
            if (controller.coverage < 0.8f) MImGui.warningText(strings.getString("lbl.mocap.low_coverage", controller.coverage * 100f))
            if (strings.tipped(ImGui.button(strings.getString("btn.mocap.show_in_project")), "btn.mocap.show_in_project")) {
                EditorViews.projectFiles.reveal(file.absolutePath)
            }
        }
        controller.error?.let { MImGui.errorText(strings.getString("lbl.mocap.failed", if (strings.hasString(it)) strings.getString(it) else it)) }
    }

    private fun setupSection() {
        if (!settingsLoaded) {
            val s = settingsManager.editorSettings.mocap
            pythonPath.set(s.pythonPath)
            modelPath.set(s.modelPath ?: "")
            settingsLoaded = true
        }
        val key = "lbl.mocap.setup"
        if (!MImGui.collapsingHeader(key, strings.label(key))) return
        var edited = false
        labelled("lbl.mocap.python_path") {
            if (ImGui.inputText("##python_path", pythonPath)) saveSetup()
            edited = ImGui.isItemDeactivatedAfterEdit()
            tooltip("lbl.mocap.python_path")
        }
        labelled("lbl.mocap.model_path") {
            val browse = strings.label("btn.mocap.browse_model")
            val trailing = TrailingButtons.begin(browse)
            if (ImGui.inputText("##model_path", modelPath)) saveSetup()
            edited = ImGui.isItemDeactivatedAfterEdit() || edited
            tooltip("lbl.mocap.model_path")
            trailing.next()
            if (strings.tipped(ImGui.button(browse), "btn.mocap.browse_model")) {
                pickModel()?.let {
                    modelPath.set(it)
                    saveSetup()
                    edited = true
                }
            }
        }
        if (edited) controller.checkSetup(download = false)
    }

    private fun saveSetup() {
        val current = settingsManager.editorSettings.mocap
        settingsManager.updateMocapSettings(current.copy(pythonPath = pythonPath.get(), modelPath = modelPath.get()))
    }

    private fun setupStatus() {
        if (!setupChecked) {
            setupChecked = true
            if (controller.setup?.ok != true) controller.checkSetup(download = false)
        }
        val checking = controller.checkingSetup
        val setup = controller.setup
        ImGui.pushTextWrapPos(statusWrapX())
        when {
            checking -> {
                val download = controller.setupDownload
                MImGui.textDisabled(
                    if (download != null) {
                        strings.getString("lbl.mocap.downloading_model", (download * 100).toInt())
                    } else {
                        strings.getString("lbl.mocap.setup_checking")
                    },
                )
            }
            setup == null -> Unit
            setup.ok -> setupReady(setup)
            else -> setupProblem(setup)
        }
        ImGui.popTextWrapPos()
        ImGui.beginDisabled(checking)
        val check = strings.label("btn.mocap.check_setup")
        if (strings.tipped(MImGui.fitButton(check), "btn.mocap.check_setup")) controller.checkSetup()
        ImGui.endDisabled()
        if (checking || setup?.ok != false) return
        val steps = strings.label("btn.mocap.setup_steps")
        MImGui.sameLineIfFits(MImGui.buttonWidth(steps))
        if (strings.tipped(MImGui.fitButton(steps), "btn.mocap.setup_steps")) openHelp()
    }

    private fun statusWrapX(): Float {
        val corner = cornerOverlay?.takeIf { it.frame == ImGui.getFrameCount() } ?: return 0f
        return corner.x - ImGui.getStyle().itemSpacingX - ImGui.getWindowPosX()
    }

    private fun setupReady(setup: SetupCheck) {
        val python = setup.python ?: "?"
        val mediapipe = setup.mediapipe ?: "?"
        if (setup.modelPending) {
            MImGui.successText(strings.getString("lbl.mocap.setup_tools_ok", python, mediapipe))
            MImGui.textDisabled(strings.getString("lbl.mocap.model_pending"))
            return
        }
        val api = strings.getString(if (setup.api == "tasks") "lbl.mocap.api.tasks" else "lbl.mocap.api.solutions")
        MImGui.successText(strings.getString("lbl.mocap.setup_ok", python, mediapipe, api))
        setup.model?.let { Tooltips.always(strings.getString("lbl.mocap.setup_model", it)) }
        setup.fallback?.let { MImGui.warningText(strings.getString("lbl.mocap.setup_fallback", it)) }
    }

    private fun setupProblem(setup: SetupCheck) {
        val hint = when (setup.hint) {
            SetupHint.INSTALL_PYTHON -> "hint.mocap.install_python"
            SetupHint.INSTALL_MEDIAPIPE -> "hint.mocap.install_mediapipe"
            SetupHint.MODEL_FILE -> "hint.mocap.model_file"
            SetupHint.UPDATE_MEDIAPIPE -> "hint.mocap.update_mediapipe"
            else -> "hint.mocap.other"
        }
        MImGui.errorText(strings.getString(hint))
        val problem = setup.problem ?: return
        if (setup.hint == SetupHint.INSTALL_PYTHON || setup.hint == SetupHint.INSTALL_MEDIAPIPE) {
            Tooltips.always(problem)
        } else {
            MImGui.textDisabled(problem)
        }
    }

    private fun labelled(key: String, control: () -> Unit) {
        MImGui.row(strings.getString(key), id = key, labelExtra = { tooltip(key) }, key = key, control = control)
    }

    private fun tooltip(key: String) {
        Tooltips.text(strings.getString("$key.tooltip"))
    }

    private fun thumbnailFor(file: File?): TextureThumbnail? {
        if (file == null || !file.isFile) return null
        if (file != thumbnailFile) {
            thumbnail?.texture?.close()
            thumbnail = runCatching { uploadPreview(file) }.getOrNull()
            thumbnailFile = file
        }
        return thumbnail
    }

    private fun decode(file: File): ThumbnailPixels {
        val loader = TextureLoader()
        val data = loader.decodeFromFile(file.absolutePath)
        try {
            val (w, h) = ThumbnailScaler.fit(data.width, data.height, PREVIEW_SIZE)
            val out = MemoryUtil.memAlloc(w * h * 4)
            ThumbnailScaler.downscale(data.pixels, data.width, data.height, out, w, h)
            return ThumbnailPixels(w, h, data.width, data.height, out)
        } finally {
            loader.discard(data)
        }
    }

    private fun pickVideo() = openDialog("dialog.mocap.video_title", "dialog.mocap.video_filter", VIDEO_PATTERNS)?.let(::File)
    private fun pickImportFile() = openDialog("dialog.mocap.import_title", "dialog.mocap.import_filter", IMPORT_PATTERNS)?.let(::File)
    private fun pickModel() = openDialog("dialog.mocap.model_title", "dialog.mocap.model_filter", listOf("*.task"))

    private fun openDialog(titleKey: String, filterKey: String, patterns: List<String>): String? {
        val start = projectManager.getProjectDirectory()?.path?.plus(File.separator)
        val buffers = patterns.map { MemoryUtil.memUTF8(it) }
        val filters = MemoryUtil.memAllocPointer(buffers.size)
        buffers.forEachIndexed { i, b -> filters.put(i, b) }
        return try {
            TinyFileDialogs.tinyfd_openFileDialog(strings.getString(titleKey), start, filters, strings.getString(filterKey), false)
        } finally {
            buffers.forEach { MemoryUtil.memFree(it) }
            MemoryUtil.memFree(filters)
        }
    }

    private companion object {
        const val BODY_ID = "##mocap_body"
        const val PREVIEW_SIZE = 512
        const val PREVIEW_WIDTH = 420f
        val VIDEO_PATTERNS = listOf("*.mp4", "*.mov", "*.avi", "*.mkv", "*.webm", "*.m4v")
        val IMPORT_PATTERNS = listOf("*.bvh", "*.fbx", "*.gltf", "*.glb")
    }
}
