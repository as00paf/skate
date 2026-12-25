package com.pafoid.skate.engine.utils

/** In order. [weight] is the step's rough share of the time. [ASSEMBLING_APK] is the editor's, after the pack. */
enum class ExportStep(val weight: Float) {
    PREPARING(0.2f),

    /** The game code in `Code/`. */
    COMPILING(1f),
    COLLECTING(1f),
    PACKING(4f),
    VERIFYING(0.5f),

    /** Puts the pack inside the game jar. */
    COPYING_JAR(1f),

    /** `jpackage`. */
    BUILDING_EXE(4f),

    /** The game jar and its start script. */
    WRITING_LAUNCHER(0.5f),

    /** Swaps the new export with the previous one. */
    REPLACING(0.3f),
    ASSEMBLING_APK(4f),
    DONE(0f),
}

/**
 * [fraction] is 0..1 of [step]; [steps] are the ones this export goes through. [waitingFor] is a file or folder another
 * program holds, while the export waits for it.
 */
data class ExportProgress(
    val step: ExportStep,
    val fraction: Float = 0f,
    val detail: String = "",
    val waitingFor: String? = null,
    val steps: List<ExportStep> = ExportStep.entries,
) {
    val overall: Float
        get() {
            if (step == ExportStep.DONE) return 1f
            val total = steps.fold(0f) { sum, s -> sum + s.weight }
            val before = steps.filter { it < step }.fold(0f) { sum, s -> sum + s.weight }
            val current = if (step in steps) step.weight * fraction.coerceIn(0f, 1f) else 0f
            return ((before + current) / total).coerceIn(0f, 1f)
        }
}

/** The steps an export with these options goes through. */
val ExportOptions.steps: List<ExportStep>
    get() = buildList {
        addAll(ExportStep.entries.filter { it <= ExportStep.VERIFYING })
        if (target.gameJar != null) {
            if (embedPack) add(ExportStep.COPYING_JAR)
            val exe = target == ExportTarget.WINDOWS && launcher == GameLauncher.EXE
            add(if (exe) ExportStep.BUILDING_EXE else ExportStep.WRITING_LAUNCHER)
        }
        add(ExportStep.REPLACING)
        if (target == ExportTarget.ANDROID) add(ExportStep.ASSEMBLING_APK)
        add(ExportStep.DONE)
    }
