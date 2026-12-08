package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.imgui.EditorModal
import com.pafoid.skate.editor.imgui.FooterButton
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.Tooltips
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.engine.core.StringManager
import imgui.ImGui
import java.io.File

private const val KEY = "dialog.reduce_mesh"

/**
 * Reduce mesh (EDT-142, AST-44 UI): a ratio slider with the [ReduceMeshSession] preview numbers, then Save (a reduced
 * copy) or Generate LODs, both written in the background with the dialog showing the work.
 */
class ReduceMeshModal(
    strings: StringManager,
    private val executor: StepExecutor,
    private val ops: MeshReducerOps = MeshReducerOps.Default,
    private val onWritten: (List<File>) -> Unit,
) : EditorModal(strings, Icons.CUBE, minWidth = 420f) {
    internal var session: ReduceMeshSession? = null
        private set

    override val titleKey = "$KEY.title"

    fun show(model: File) {
        session = ReduceMeshSession(model, executor, ops, onWritten).also { it.requestPreview() }
        open()
    }

    override fun content() {
        val s = session ?: return
        MImGui.wrappedText(strings.getString("$KEY.source", s.source.name))

        val percent = floatArrayOf(s.ratio * 100f)
        ImGui.setNextItemWidth(-1f)
        if (ImGui.sliderFloat("##reduce_ratio", percent, ReduceMeshSession.MIN_RATIO * 100f, 100f, strings.getString("$KEY.ratio_format"))) {
            s.ratio = percent[0] / 100f
        }
        Tooltips.show(strings, "$KEY.ratio.tooltip")
        // The preview imports the model: once per release, not per slider frame.
        if (ImGui.isItemDeactivatedAfterEdit()) s.requestPreview()

        val p = s.preview
        if (p == null) {
            ImGui.textDisabled(strings.getString("$KEY.preview_pending"))
        } else {
            MImGui.wrappedText(strings.getString("$KEY.triangles", p.originalTriangles, p.reducedTriangles, (s.previewRatio ?: s.ratio) * 100f))
            MImGui.wrappedText(strings.getString("$KEY.error", p.relativeError * 100f))
            val skipped = p.meshes.count { it.skipped != null }
            if (skipped > 0) ImGui.textDisabled(strings.getString("$KEY.skipped", skipped))
        }

        when (s.busy) {
            ReduceMeshSession.Work.PREVIEW -> ImGui.textDisabled(strings.getString("$KEY.working.preview"))
            ReduceMeshSession.Work.SAVE -> ImGui.textDisabled(strings.getString("$KEY.working.save"))
            ReduceMeshSession.Work.LODS -> {
                ImGui.textDisabled(strings.getString("$KEY.working.lods"))
                ImGui.progressBar(s.progress, -1f, 0f)
            }
            null -> Unit
        }
        when (val o = s.outcome) {
            is ReduceMeshSession.Outcome.Saved -> MImGui.wrappedText(strings.getString("$KEY.saved", o.file.name))
            is ReduceMeshSession.Outcome.LodsWritten -> MImGui.wrappedText(strings.getString("$KEY.lods_written", o.files.joinToString { it.first.name }))
            is ReduceMeshSession.Outcome.Failed -> MImGui.warningText(strings.getString("$KEY.failed", o.reason))
            null -> Unit
        }
    }

    override fun buttons(): List<FooterButton> {
        val idle = session?.canWrite == true
        return listOf(
            FooterButton("btn.close", FooterButton.Role.CANCEL),
            FooterButton("$KEY.generate_lods", FooterButton.Role.APPLY, enabled = idle, closes = false) { session?.generateLods() },
            FooterButton("$KEY.save", FooterButton.Role.PRIMARY, enabled = idle, closes = false) { session?.save() },
        )
    }
}
