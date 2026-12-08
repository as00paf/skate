package com.pafoid.skate.editor.ui.windows.assets

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.project.SaveConfigFileCommand
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.imgui.label
import com.pafoid.skate.editor.imgui.tipped
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.destruction.FractureData
import com.pafoid.skate.engine.physics3d.destruction.FractureFormat
import com.pafoid.skate.engine.physics3d.destruction.FracturePiece
import com.pafoid.skate.engine.physics3d.destruction.HullWire
import imgui.ImGui
import imgui.flag.ImGuiTableFlags
import imgui.type.ImBoolean
import org.joml.Vector3f
import java.io.File
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private const val FRACTURE = "fracture.file"

/**
 * Edits of one `.skfracture` until Apply or Revert (PHY-29 §11, slice 29f): the anchored and persistent flags of its
 * pieces. Reloads when another file is shown, or when the file changes on disk while nothing is being edited. Pure.
 */
class FractureFileDraft {
    var file: File? = null
        private set
    private var saved: FractureData? = null

    var data: FractureData = FractureData()
        private set

    /** The file can't be read (malformed, newer version): nothing to edit. */
    var error: String? = null
        private set

    val dirty: Boolean get() = saved != null && data != saved

    fun show(file: File, text: String) {
        if (file == this.file && dirty) return
        this.file = file
        val parsed = runCatching { FractureFormat.decode(text) }
        error = parsed.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        saved = parsed.getOrNull()
        revert()
    }

    fun setAnchored(index: Int, on: Boolean) = edit(index) { it.copy(anchored = on, persistent = it.persistent && !on) }

    /** Persistent and anchored exclude each other: a persistent piece moves, an anchored one never does. */
    fun setPersistent(index: Int, on: Boolean) = edit(index) { it.copy(persistent = on, anchored = it.anchored && !on) }

    private fun edit(index: Int, change: (FracturePiece) -> FracturePiece) {
        if (index !in data.pieces.indices) return
        data = data.copy(pieces = data.pieces.mapIndexed { i, p -> if (i == index) change(p) else p })
    }

    fun revert() {
        data = saved ?: FractureData()
    }

    fun applied() {
        saved = data
    }

    fun text(): String = FractureFormat.encode(data) + "\n"

    companion object {
        fun handles(file: File): Boolean = file.name.lowercase().endsWith(".${FractureData.EXTENSION}")
    }
}

/** The small turntable view of the pieces' hulls in the file inspector: an orthographic projection fitted to a box. Pure. */
object FractureView {
    /** Screen points (x, y pairs) of [points] seen from [yaw] radians about Y and [pitch] down, fitted into [w]×[h]. */
    fun project(points: List<Vector3f>, yaw: Float, pitch: Float, w: Float, h: Float, margin: Float = 8f): FloatArray {
        val out = FloatArray(points.size * 2)
        if (points.isEmpty()) return out
        val cy = cos(yaw); val sy = sin(yaw); val cp = cos(pitch); val sp = sin(pitch)
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        points.forEachIndexed { i, p ->
            val x = p.x * cy + p.z * sy
            val z = -p.x * sy + p.z * cy
            val y = p.y * cp - z * sp
            out[i * 2] = x
            out[i * 2 + 1] = -y // screen y grows down
            minX = minOf(minX, x); maxX = maxOf(maxX, x); minY = minOf(minY, -y); maxY = maxOf(maxY, -y)
        }
        val scale = minOf((w - 2 * margin) / max(maxX - minX, 1e-6f), (h - 2 * margin) / max(maxY - minY, 1e-6f))
        val ox = (w - (maxX - minX) * scale) / 2f - minX * scale
        val oy = (h - (maxY - minY) * scale) / 2f - minY * scale
        for (i in points.indices) {
            out[i * 2] = out[i * 2] * scale + ox
            out[i * 2 + 1] = out[i * 2 + 1] * scale + oy
        }
        return out
    }
}

/**
 * The Properties window section for a `.skfracture` selected in the Project window (PHY-29 §11, slice 29f): the model
 * it belongs to, a turntable view of the pieces' hull wireframes (the selected piece highlighted), and the piece list
 * with anchored and persistent toggles, then Revert and Apply. Apply is a [SaveConfigFileCommand]: undoable, and a failed
 * write keeps the edits. Hulls, centres and volumes are measured from the model, so they are shown, not edited.
 */
class FractureFileInspector(
    private val strings: StringManager,
    /** Runs the save as an undoable command; the editor's undo manager reports a failure in the error dialog. */
    private val execute: (Command) -> Unit = { it.execute() },
) : FileInspector {
    internal val draft = FractureFileDraft()
    private var loadedFor: Pair<File, Long>? = null
    private var selected = -1

    override fun handles(file: File): Boolean = FractureFileDraft.handles(file)

    internal fun refresh(file: File) {
        // EDT-157: unsaved edits stay until Apply or Revert, and the file is not marked as read meanwhile, so a version
        // written on disk in between (a re-bake) is loaded after Revert instead of the stale copy.
        if (file == draft.file && draft.dirty) return
        val key = file to file.lastModified()
        if (key == loadedFor && file == draft.file) return
        if (file != draft.file) selected = -1
        loadedFor = key
        runCatching { file.readText() }.getOrNull()?.let { draft.show(file, it) }
    }

    /** True when [file] changed on disk since the draft read it: Revert loads that version, Apply overwrites it. */
    internal fun changedOnDisk(file: File): Boolean = draft.dirty && loadedFor?.let { it.first == file && it.second != file.lastModified() } == true

    /** Saves the draft to [file]; false when the write failed. */
    internal fun apply(file: File): Boolean {
        val command = SaveConfigFileCommand(file, draft.text())
        execute(command)
        if (!command.wasSuccessful()) return false
        draft.applied()
        loadedFor = file to file.lastModified()
        return true
    }

    override fun render(file: File) {
        refresh(file)
        // EDT-157: every text of the panel wraps at the dock's edge (long file names, model paths, the hint, the summary).
        ImGui.pushTextWrapPos(0f)
        try {
            content(file)
        } finally {
            ImGui.popTextWrapPos()
        }
    }

    private fun content(file: File) {
        ImGui.text("${Icons.CUBE} ${file.name}")
        MImGui.textDisabled(strings.getString("$FRACTURE.hint"))
        ImGui.separator()
        ImGui.spacing()
        draft.error?.let {
            warning(strings.getString("$FRACTURE.invalid", it))
            return
        }
        val data = draft.data
        MImGui.row(strings.getString("$FRACTURE.model"), "fracture.model") { ImGui.textDisabled(data.model.ifBlank { "-" }) }
        MImGui.row(strings.getString("$FRACTURE.interior"), "fracture.interior") { ImGui.textDisabled(data.interiorMaterial.ifBlank { "-" }) }
        ImGui.textDisabled(strings.getString("$FRACTURE.summary", data.pieces.size, data.pieces.count { it.anchored }, data.pieces.count { it.persistent }, data.totalVolume))
        view(data)
        pieces(data)

        ImGui.spacing()
        if (changedOnDisk(file)) warning(strings.getString("lbl.file_inspector.changed_on_disk"))
        ImGui.beginDisabled(!draft.dirty)
        if (strings.tipped(ImGui.button(strings.label("btn.config.revert", "${Icons.UNDO} ")), "btn.config.revert")) draft.revert()
        ImGui.sameLine()
        if (strings.tipped(ImGui.button(strings.label("btn.config.apply", "${Icons.CHECK} ")), "btn.config.apply")) apply(file)
        ImGui.endDisabled()
    }

    /** A warning that wraps at the panel's edge (the reason can be a long parser message). */
    private fun warning(text: String) {
        ImGui.pushTextWrapPos(0f)
        MImGui.warningText("${Icons.INFO} $text")
        ImGui.popTextWrapPos()
    }

    private fun view(data: FractureData) {
        val width = ImGui.getContentRegionAvailX()
        val height = minOf(width, VIEW_HEIGHT)
        if (width <= 0f || data.pieces.isEmpty()) return
        val origin = ImGui.getCursorScreenPos()
        val draw = ImGui.getWindowDrawList()
        draw.addRectFilled(origin.x, origin.y, origin.x + width, origin.y + height, ImGui.getColorU32(0.1f, 0.1f, 0.12f, 1f))
        val all = data.pieces.flatMap { it.hull }
        val screen = FractureView.project(all, (ImGui.getTime() * TURN_SPEED).toFloat(), PITCH, width, height)
        val wires = HullWire.of(data)
        var base = 0
        data.pieces.forEachIndexed { i, piece ->
            val color = when {
                i == selected -> ImGui.getColorU32(1f, 1f, 1f, 1f)
                piece.anchored -> ImGui.getColorU32(0.6f, 0.6f, 0.6f, 1f)
                piece.persistent -> ImGui.getColorU32(0.2f, 0.8f, 1f, 1f)
                else -> ImGui.getColorU32(1f, 0.55f, 0.1f, 0.8f)
            }
            for ((a, b) in wires[i]) {
                val p = (base + a) * 2
                val q = (base + b) * 2
                draw.addLine(origin.x + screen[p], origin.y + screen[p + 1], origin.x + screen[q], origin.y + screen[q + 1], color, if (i == selected) 2f else 1f)
            }
            base += piece.hull.size
        }
        ImGui.dummy(width, height)
        Tooltips.showIfPresent(strings, "$FRACTURE.view${Tooltips.SUFFIX}")
    }

    private fun pieces(data: FractureData) {
        val flags = ImGuiTableFlags.RowBg or ImGuiTableFlags.BordersInnerH or ImGuiTableFlags.SizingStretchProp or ImGuiTableFlags.ScrollY
        val rows = minOf(data.pieces.size, MAX_VISIBLE_ROWS) + 1
        if (!ImGui.beginTable("##fracture.pieces", 4, flags, 0f, ImGui.getFrameHeightWithSpacing() * rows)) return
        ImGui.tableSetupScrollFreeze(0, 1)
        ImGui.tableSetupColumn(strings.getString("$FRACTURE.piece"))
        ImGui.tableSetupColumn(strings.getString("$FRACTURE.volume"))
        ImGui.tableSetupColumn(strings.getString("$FRACTURE.anchored"))
        ImGui.tableSetupColumn(strings.getString("$FRACTURE.persistent"))
        ImGui.tableHeadersRow()
        data.pieces.forEachIndexed { i, piece ->
            ImGui.pushID(i)
            ImGui.tableNextRow()
            ImGui.tableNextColumn()
            if (ImGui.selectable(piece.meshPart.ifBlank { "#${piece.partIndex}" }, i == selected)) selected = if (i == selected) -1 else i
            Tooltips.showIfPresent(strings, "$FRACTURE.piece${Tooltips.SUFFIX}")
            ImGui.tableNextColumn()
            ImGui.textDisabled("%.4f m3 · %d".format(piece.volume, piece.hull.size))
            ImGui.tableNextColumn()
            val anchored = ImBoolean(piece.anchored)
            if (ImGui.checkbox("##anchored", anchored)) draft.setAnchored(i, anchored.get())
            Tooltips.showIfPresent(strings, "$FRACTURE.anchored${Tooltips.SUFFIX}")
            ImGui.tableNextColumn()
            val persistent = ImBoolean(piece.persistent)
            if (ImGui.checkbox("##persistent", persistent)) draft.setPersistent(i, persistent.get())
            Tooltips.showIfPresent(strings, "$FRACTURE.persistent${Tooltips.SUFFIX}")
            ImGui.popID()
        }
        ImGui.endTable()
    }

    private companion object {
        const val VIEW_HEIGHT = 220f
        const val TURN_SPEED = 0.5
        const val PITCH = 0.45f
        const val MAX_VISIBLE_ROWS = 12
    }
}
