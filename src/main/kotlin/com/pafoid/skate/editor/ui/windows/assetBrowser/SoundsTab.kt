package com.pafoid.skate.editor.ui.windows.assetBrowser

import com.pafoid.skate.editor.automation.UiProbe
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.contextPopupId
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.assets.data.SoundSource
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import imgui.flag.ImGuiTableColumnFlags
import imgui.flag.ImGuiTableFlags
import imgui.type.ImString
import java.awt.Desktop
import java.io.File

class SoundsTab(
    private val engine: Engine,
    stringManager: StringManager,
) : AssetBrowserTab(engine.assetsManager, stringManager) {

    private var playingSource: SoundSource? = null
    private var currentPlayingFile: File? = null

    override fun imgui(label: String, searchText: ImString) {
        refreshOnProjectChange()
        durations.pump()
        content(label) { renderTable(label, searchText) }
    }

    private fun renderTable(label: String, searchText: ImString) {
        val files = entries.filter { it.name.contains(searchText.get(), ignoreCase = true) }
        if (renderEmptyState(entries.size, files.size, searchText)) return

        val tableFlags = ImGuiTableFlags.RowBg or 
                         ImGuiTableFlags.BordersInnerV or 
                         ImGuiTableFlags.ScrollY or 
                         ImGuiTableFlags.Resizable
        
        if (ImGui.beginTable("##${label}Table", 4, tableFlags)) {
            ImGui.tableSetupColumn("##icon", ImGuiTableColumnFlags.WidthFixed, 24f)
            ImGui.tableSetupColumn(stringManager.getString("lbl.name"), ImGuiTableColumnFlags.WidthStretch)
            ImGui.tableSetupColumn(stringManager.getString("lbl.duration"), ImGuiTableColumnFlags.WidthFixed, 60f)
            ImGui.tableSetupColumn("##play", ImGuiTableColumnFlags.WidthFixed, 40f)
            
            ImGui.tableHeadersRow()

            for (entry in files) {
                ImGui.tableNextRow()
                renderSoundRow(entry)
            }
            ImGui.endTable()
        }
    }

    private fun renderSoundRow(entry: BrowserEntry) {
        val file = entry.file
        ImGui.pushID(file.absolutePath)
        // Length comes from a worker; the sound itself loads only when played
        val duration = durations.get(file)
        val durationText = duration?.let { "%.2fs".format(it) } ?: "..."
        val isPlaying = currentPlayingFile == file && playingSource?.isPlaying() == true

        ImGui.tableNextColumn()
        ImGui.text(Icons.MUSIC)

        ImGui.tableNextColumn()
        // The context menu and drag source attach to the last item, so they must follow the selectable directly: the
        // engine badge is text with no ID, and a drag source on it is an ImGui assert, which aborts the editor.
        ImGui.selectable(file.name, false).also { UiProbe.item(null, file.name) }

        if (ImGui.beginPopupContextItem(contextPopupId("sound"))) {
            val playStopLabel = if (isPlaying) 
                "${Icons.STOP} ${stringManager.getString("context.asset_browser.play_stop")}" 
            else 
                "${Icons.PLAY} ${stringManager.getString("context.asset_browser.play_stop")}"
            
            if (ImGui.menuItem(playStopLabel)) {
                handlePlayback(file)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.PLUS} ${stringManager.getString("context.asset_browser.add_to_gameobject")}"), "context.asset_browser.add_to_gameobject")) {
                addSoundToSelectedObject(entry.path)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.EXTERNAL_LINK} ${stringManager.getString("context.asset_browser.open_external")}"), "context.asset_browser.open_external")) {
                Desktop.getDesktop().open(file)
            }
            if (stringManager.tipped(ImGui.menuItem("${Icons.FOLDER} ${stringManager.getString("context.asset_browser.show_in_folder")}"), "context.asset_browser.show_in_folder")) {
                Desktop.getDesktop().open(file.parentFile)
            }
            ImGui.separator()
            if (stringManager.tipped(ImGui.menuItem("${Icons.INFO} ${stringManager.getString("context.asset_browser.properties")}"), "context.asset_browser.properties")) {
                engine.logger.logEditor("Sound: ${file.name}, Duration: $durationText, Path: ${file.absolutePath}")
            }
            EngineCopyMenu.items(stringManager, engine.eventSystem, entry)
            ImGui.endPopup()
        }
        
        if (ImGui.beginDragDropSource()) {
            ImGui.setDragDropPayload("SOUND", entry.path)
            ImGui.text("${Icons.MUSIC} ${file.name}")
            ImGui.textColored(0.7f, 0.7f, 0.7f, 1f, stringManager.getString("lbl.sounds.drag_duration", duration ?: 0f))
            ImGui.textColored(0.5f, 0.5f, 0.5f, 1f, stringManager.getString("lbl.sounds.drop_hint"))
            ImGui.endDragDropSource()
        }

        if (entry.badges.isNotEmpty()) {
            ImGui.sameLine()
            ImGui.textDisabled(EngineBadges.inline(stringManager, entry))
            Tooltips.always(entry.badges.joinToString("\n") { stringManager.getString(it.tooltipKey) })
        }

        ImGui.tableNextColumn()
        ImGui.text(durationText)

        ImGui.tableNextColumn()
        val buttonIcon = if (isPlaying) Icons.STOP else Icons.PLAY
        val tooltipKey = if (isPlaying) "tooltip.stop_sound" else "tooltip.play_sound"
        
        if (ImGui.button(buttonIcon, -1f, 0f)) {
            handlePlayback(file)
        }
        Tooltips.text(stringManager.getString(tooltipKey))

        ImGui.popID()
    }

    private fun addSoundToSelectedObject(soundPath: String) {
        // Future enhancement: Add AudioComponent to selected GameObject with this sound
        engine.logger.logEditor("Add sound to object not yet implemented: $soundPath")
    }

    private fun handlePlayback(file: File) {
        val isPlaying = currentPlayingFile == file && playingSource?.isPlaying() == true
        
        if (isPlaying) {
            playingSource?.close()
            playingSource = null
            currentPlayingFile = null
        } else {
            // Stop any currently playing sound
            playingSource?.close()

            playingSource = null
            currentPlayingFile = null
            // No audio device: say so instead of calling OpenAL without a context, which throws an Error
            val audio = engine.audioEngine
            if (!audio.isInitialized) {
                engine.logger.logEditor("SoundsTab: Audio is unavailable - cannot preview '${file.name}'", LogLevel.WARN)
                return
            }
            try {
                audio.ensureContextCurrent()
                val buffer = assetsManager.getSound(file.absolutePath)
                if (buffer.bufferId != -1) {
                    currentPlayingFile = file
                    playingSource = audio.createSource(looping = false, relative = true).apply {
                        setBuffer(buffer.bufferId)
                        play()
                    }
                }
            } catch (e: Exception) {
                engine.logger.logEditor("SoundsTab: Failed to load sound '${file.name}' - ${e.message}", LogLevel.ERROR)
                currentPlayingFile = null
            }
        }
    }

    private val durations = AsyncAssetCache<File, Float, Float>(
        io = { job -> engine.jobSystem.runIO { job() } },
        decode = SoundDurations::of,
        upload = { _, seconds -> seconds },
        uploadsPerFrame = 64,
    )

    override fun onProjectChanged() = durations.clear()

    fun destroy() {
        playingSource?.close()
        playingSource = null
        currentPlayingFile = null
    }
}
