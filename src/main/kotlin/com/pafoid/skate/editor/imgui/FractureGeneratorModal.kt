package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.events.FractureAction
import com.pafoid.skate.editor.imgui.data.Icons
import com.pafoid.skate.editor.ui.handlers.FractureActionHandler
import com.pafoid.skate.engine.assets.cpumesh.CpuMesh
import com.pafoid.skate.engine.assets.cpumesh.CpuMeshReader
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.destruction.FractureGenerator
import imgui.ImGui
import imgui.type.ImBoolean
import imgui.type.ImInt
import java.io.File
import kotlin.random.Random

/**
 * The fracture generator's choices (PHY-53, PHY-29 §11): piece count, seed, interior material (by index into the
 * model's [materials], -1 for the surface's own) and whether a base stays. Pure, so the modal's logic is tested.
 */
class FractureGeneratorDraft(val materials: List<String>) {
    var pieces = FractureGenerator.DEFAULT_PIECES
        set(value) { field = value.coerceIn(FractureGenerator.MIN_PIECES, FractureGenerator.MAX_PIECES) }
    var seed = 1
    var interior = -1
        set(value) { field = value.coerceIn(-1, materials.size - 1) }
    var keepBase = false

    fun settings() = FractureGenerator.Settings(
        pieces = pieces, seed = seed.toLong(), interiorMaterial = materials.getOrNull(interior).orEmpty(), keepBase = keepBase,
    )

    /** A new seed, never the current one. */
    fun reroll(random: Random = Random.Default) {
        var next = seed
        while (next == seed) next = random.nextInt(1, Int.MAX_VALUE)
        seed = next
    }

    companion object {
        /** The preview's summary for [result] on the model file [fileName]: string key and its arguments. */
        fun summary(result: FractureGenerator.Result, fileName: String): Pair<String, List<Any>> = when (result) {
            is FractureGenerator.Result.Rejected -> FractureActionHandler.rejectionKey(result.reason) to listOf(fileName)
            is FractureGenerator.Result.Generated -> "dialog.fracture_generator.preview_result" to listOf(
                result.data.pieces.size, result.data.pieces.count { it.anchored },
                percent(result.smallestShare), percent(result.largestShare), result.dustPieces,
            )
        }

        private fun percent(share: Float) = Math.round(share * 1000f) / 10f
    }
}

/**
 * Asset Browser › Generate Fracture… (PHY-53): the generator's settings for one model, a Preview that cuts it without
 * saving and reports the pieces, and Generate, which publishes [FractureAction.Generate] (the handler saves
 * `<model>_fractured.obj` and its `.skfracture`, one undo step). Opened by [FractureAction.OpenGenerator].
 */
class FractureGeneratorModal(
    private val eventSystem: EventSystem,
    strings: StringManager,
    private val readMesh: (File) -> CpuMesh = { CpuMeshReader.read(it.absolutePath) },
) : EditorModal(strings, Icons.CUBES, minWidth = 420f) {
    private var model: File? = null
    private var source: FractureActionHandler.Source? = null
    private var draft = FractureGeneratorDraft(emptyList())
    private var summary: String? = null

    /** EDT-159: the last cut and the settings it was made with, shared by Preview and Generate. */
    private var lastCut: Pair<FractureGenerator.Settings, FractureGenerator.Result>? = null

    /** What the preview line shows now (null: nothing); for tests. */
    internal val shownSummary: String? get() = summary

    private val pieces = ImInt()
    private val seed = ImInt()
    private val keepBase = ImBoolean()

    override val titleKey = "dialog.fracture_generator.title"

    init {
        eventSystem.subscribe<FractureAction.OpenGenerator> { show(it.model) }
    }

    fun show(file: File) {
        model = file
        val read = FractureActionHandler.sourceOf(file, readMesh)
        source = read
        draft = FractureGeneratorDraft(read.materials)
        summary = read.failure?.let { strings.getString("msg.fracture.load_failed", file.name, it) }
        lastCut = null
        open()
    }

    override fun content() {
        val file = model ?: return
        ImGui.textDisabled(file.name)
        pieces.set(draft.pieces)
        if (ImGui.sliderInt(strings.label(KEY_PIECES), pieces.data, FractureGenerator.MIN_PIECES, FractureGenerator.MAX_PIECES)) {
            draft.pieces = pieces.get()
            summary = null
        }
        Tooltips.showIfPresent(strings, KEY_PIECES + Tooltips.SUFFIX)
        seed.set(draft.seed)
        if (ImGui.inputInt(strings.label(KEY_SEED), seed)) {
            draft.seed = seed.get()
            summary = null
        }
        Tooltips.showIfPresent(strings, KEY_SEED + Tooltips.SUFFIX)
        ImGui.sameLine()
        if (strings.tipped(ImGui.button("${Icons.ARROW_ROTATE}##fracture_reroll"), KEY_REROLL)) {
            draft.reroll()
            summary = null
        }
        val none = strings.getString(KEY_INTERIOR_SURFACE)
        if (ImGui.beginCombo(strings.label(KEY_INTERIOR), draft.materials.getOrNull(draft.interior) ?: none)) {
            if (ImGui.selectable(none, draft.interior < 0)) draft.interior = -1
            draft.materials.forEachIndexed { i, name -> if (ImGui.selectable("$name##m$i", draft.interior == i)) draft.interior = i }
            ImGui.endCombo()
        }
        Tooltips.showIfPresent(strings, KEY_INTERIOR + Tooltips.SUFFIX)
        keepBase.set(draft.keepBase)
        if (ImGui.checkbox(strings.label(KEY_BASE), keepBase)) {
            draft.keepBase = keepBase.get()
            summary = null
        }
        Tooltips.showIfPresent(strings, KEY_BASE + Tooltips.SUFFIX)
        ImGui.spacing()
        ImGui.beginDisabled(source?.mesh == null)
        if (strings.tipped(ImGui.button(strings.label(KEY_PREVIEW)), KEY_PREVIEW)) summary = previewText(file)
        ImGui.endDisabled()
        summary?.let { ImGui.textWrapped(it) }
    }

    private fun previewText(file: File): String {
        val read = source ?: return ""
        val result = cut(file) ?: return read.failure.orEmpty()
        val (key, args) = FractureGeneratorDraft.summary(result, file.name)
        return strings.getString(key, *args.toTypedArray())
    }

    /** Cuts [file] with the current settings, or reuses the last cut made with the same settings. */
    private fun cut(file: File): FractureGenerator.Result? {
        val settings = draft.settings()
        lastCut?.takeIf { it.first == settings }?.let { return it.second }
        val read = source ?: return null
        return FractureActionHandler.previewOf(file, settings, read)?.also { lastCut = settings to it }
    }

    /**
     * Generate (EDT-159): publishes [FractureAction.Generate] and returns true when the model can be cut with these
     * settings. When the generator refuses it (not closed, too many triangles), the modal stays open and the preview
     * line says why, instead of closing with the reason only in the console.
     */
    internal fun generate(): Boolean {
        val file = model ?: return false
        val result = cut(file)
        if (result !is FractureGenerator.Result.Generated) {
            summary = previewText(file)
            return false
        }
        eventSystem.publish(FractureAction.Generate(file, draft.settings()))
        model = null
        return true
    }

    override fun buttons() = listOf(
        FooterButton("btn.cancel", FooterButton.Role.CANCEL) { model = null },
        // closes = false: the popup closes only once the cut succeeded (a refused model keeps it open with the reason)
        FooterButton(KEY_GENERATE, FooterButton.Role.PRIMARY, enabled = source?.mesh != null, closes = false) {
            if (generate()) ImGui.closeCurrentPopup()
        },
    )

    private companion object {
        const val KEY_PIECES = "dialog.fracture_generator.pieces"
        const val KEY_SEED = "dialog.fracture_generator.seed"
        const val KEY_REROLL = "dialog.fracture_generator.reroll"
        const val KEY_INTERIOR = "dialog.fracture_generator.interior"
        const val KEY_INTERIOR_SURFACE = "dialog.fracture_generator.interior_surface"
        const val KEY_BASE = "dialog.fracture_generator.keep_base"
        const val KEY_PREVIEW = "dialog.fracture_generator.preview"
        const val KEY_GENERATE = "dialog.fracture_generator.generate"
    }
}
