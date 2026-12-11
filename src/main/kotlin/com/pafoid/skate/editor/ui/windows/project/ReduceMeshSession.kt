package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.loading.StepExecutor
import com.pafoid.skate.engine.assets.simplify.ModelReducer
import com.pafoid.skate.engine.assets.simplify.ModelReduction
import java.io.File

interface MeshReducerOps {
    fun preview(source: File, ratio: Float): ModelReduction
    fun reduce(source: File, target: File, ratio: Float): ModelReduction
    fun reducedFile(source: File, ratio: Float): File
    fun lodFile(source: File, level: Int): File
    val lodRatios: List<Float>

    object Default : MeshReducerOps {
        override fun preview(source: File, ratio: Float) = ModelReducer.preview(source, ratio)
        override fun reduce(source: File, target: File, ratio: Float) = ModelReducer.reduce(source, target, ratio)
        override fun reducedFile(source: File, ratio: Float) = ModelReducer.reducedFile(source, ratio)
        override fun lodFile(source: File, level: Int) = ModelReducer.lodFile(source, level)
        override val lodRatios: List<Float> get() = ModelReducer.DEFAULT_LOD_RATIOS
    }
}

class ReduceMeshSession(
    val source: File,
    private val executor: StepExecutor,
    private val ops: MeshReducerOps = MeshReducerOps.Default,
    private val onWritten: (List<File>) -> Unit = {},
) {
    enum class Work { PREVIEW, SAVE, LODS }

    sealed class Outcome {
        data class Saved(val file: File, val reduction: ModelReduction) : Outcome()
        data class LodsWritten(val files: List<Pair<File, ModelReduction>>) : Outcome()
        data class Failed(val reason: String) : Outcome()
    }

    /** Share of the triangles to keep, [MIN_RATIO]..1. */
    var ratio: Float = DEFAULT_RATIO
        set(value) {
            field = value.coerceIn(MIN_RATIO, 1f)
        }

    var preview: ModelReduction? = null
        private set
    var previewRatio: Float? = null
        private set

    var busy: Work? = null
        private set

    var progress: Float = 0f
        private set

    var outcome: Outcome? = null
        private set

    val canWrite: Boolean get() = busy == null

    /** Computes the preview for [ratio] in the background; while busy, the finished preview asks again if [ratio] moved. */
    fun requestPreview() {
        if (busy != null) return
        val r = ratio
        busy = Work.PREVIEW
        executor.background {
            val result = runCatching { ops.preview(source, r) }
            executor.main {
                busy = null
                result.onSuccess { preview = it; previewRatio = r }
                    .onFailure { outcome = Outcome.Failed(reason(it)) }
                if (r != ratio) requestPreview()
            }
        }
    }

    fun save() {
        if (busy != null) return
        val r = ratio
        busy = Work.SAVE
        outcome = null
        executor.background {
            val target = ops.reducedFile(source, r)
            val result = runCatching { ops.reduce(source, target, r) }
            executor.main {
                busy = null
                outcome = result.fold({ Outcome.Saved(target, it) }, { Outcome.Failed(reason(it)) })
                if (result.isSuccess) onWritten(listOf(target))
                catchUpPreview()
            }
        }
    }

    fun generateLods() {
        if (busy != null) return
        val ratios = ops.lodRatios
        busy = Work.LODS
        progress = 0f
        outcome = null
        executor.background {
            val written = mutableListOf<Pair<File, ModelReduction>>()
            val failure = runCatching {
                ratios.forEachIndexed { i, r ->
                    val target = ops.lodFile(source, i + 1)
                    written += target to ops.reduce(source, target, r)
                    val done = (i + 1f) / ratios.size
                    executor.main { progress = done }
                }
            }.exceptionOrNull()
            executor.main {
                busy = null
                outcome = failure?.let { Outcome.Failed(reason(it)) } ?: Outcome.LodsWritten(written.toList())
                if (written.isNotEmpty()) onWritten(written.map { it.first })
                catchUpPreview()
            }
        }
    }

    private fun catchUpPreview() {
        if (previewRatio != ratio) requestPreview()
    }

    private fun reason(t: Throwable) = t.message ?: t.javaClass.simpleName

    companion object {
        const val MIN_RATIO = 0.01f
        const val DEFAULT_RATIO = 0.5f
    }
}
