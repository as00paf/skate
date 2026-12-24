package com.pafoid.skate.editor.ui.actions

import com.pafoid.skate.editor.operations.CookedImport
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.ImportCacheOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.engine.assets.cooked.ImportCache
import kotlinx.serialization.json.JsonObject
import java.io.File

class ImportCacheActions(
    private val session: EditorSession,
    private val reimportBlend: (File) -> Unit = {},
) {
    private val jobs get() = session.engine.jobSystem

    val projectDir: File? get() = session.projects.getProjectDirectory()

    fun measure(onResult: (Long) -> Unit) {
        val dir = projectDir ?: return
        inBackground({ runCatching { ImportCache.shared(dir).sizeOnDisk }.getOrDefault(0L) }, onResult)
    }

    fun clear(onResult: (Boolean) -> Unit) =
        inBackground({ ImportCacheOps.clear.invoke(session, JsonObject(emptyMap())) is OpResult.Ok }, onResult)

    fun applyBudget(onDone: () -> Unit) {
        val sweep = projectDir?.let(session.projects::sweepImportCache) ?: return
        sweep.invokeOnCompletion { jobs.runOnMain { onDone() } }
    }

    fun reimport(file: File) {
        if (isBlend(file)) reimportBlend(file) else CookedImport.of(file)?.let { reimportCooked(it, file) }
    }

    private fun reimportCooked(import: CookedImport, file: File) {
        val dir = projectDir ?: return
        inBackground({ runCatching { import.forget(dir, file) } }) {
            val reloading = import.reload(session.engine.assetsManager, file)
            val key = if (reloading) "toast.reimport.reloading" else "toast.reimport.next_use"
            session.toast(session.engine.stringManager.getString(key, file.name), false)
        }
    }

    private fun <T> inBackground(work: () -> T, onMain: (T) -> Unit) {
        jobs.runIO {
            val result = work()
            jobs.runOnMain { onMain(result) }
        }
    }

    companion object {
        fun canReimport(file: File): Boolean = isBlend(file) || CookedImport.of(file) != null

        private fun isBlend(file: File) = file.extension.equals("blend", ignoreCase = true)
    }
}
