package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.operations.ClothReport
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.physics3d.cloth.ClothPreset
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile

internal object ClothRows {
    val SHEET_PRESETS = listOf(ClothPreset.FLAG, ClothPreset.CAPE)

    private val MAIN = setOf(
        "rows", "columns", "freeBelowBone", "freeBelowOffset", "maxDistanceTop", "maxDistanceBottom", "damping", "drag",
        "windScale", "mass",
    )

    private val GARMENT_ONLY = setOf(
        "shape", "freeBelowBone", "freeBelowOffset", "blendBand", "weightSource", "pinBones", "colliderBones",
        "maxInset", "friction", "collisionMargin",
    )

    private val ALL = FieldKind.nestedFields(ClothProfile::class.java).map { it.name }.toSet()

    fun presets(strings: StringManager, presets: List<ClothPreset>, pick: (ClothPreset) -> Unit) =
        SetupCard.choiceRow(strings, presets.map { SetupCard.Choice(presetKey(it)) { pick(it) } })

    fun presetKey(preset: ClothPreset) = "cloth.preset.${preset.name.lowercase()}"

    fun profile(engine: Engine, profile: ClothProfile, garment: Boolean) {
        val shown = if (garment) ALL else ALL - GARMENT_ONLY
        StructuredFields.fields(engine, profile, shown intersect MAIN)
        SetupCard.advanced(engine.stringManager, "cloth") {
            StructuredFields.fields(engine, profile, shown - MAIN)
        }
    }

    @Suppress("SpreadOperator")
    fun report(strings: StringManager, report: ClothReport) {
        if (report.built) {
            wrappedHint(strings.getString("cloth.summary", report.particles, report.pinned, report.constraints))
            if (report.pins.isNotEmpty()) {
                wrappedHint(strings.getString("cloth.report.pins", report.pins.distinct().joinToString()))
            }
            report.paletteBones?.let { wrappedHint(strings.getString("cloth.report.palette", it)) }
        }
        report.problems.forEach { wrappedWarning(strings.getString(it.key, *it.args.toTypedArray())) }
        if (report.problems.isEmpty()) MImGui.successText(strings.getString("cloth.report.ok"))
    }
}
