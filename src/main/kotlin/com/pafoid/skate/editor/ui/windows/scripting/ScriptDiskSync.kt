package com.pafoid.skate.editor.ui.windows.scripting

import com.pafoid.skate.editor.events.EditorError
import com.pafoid.skate.editor.operations.DiskConflict
import com.pafoid.skate.editor.operations.DiskConflictKind
import com.pafoid.skate.editor.scripting.DiskSync
import com.pafoid.skate.editor.scripting.ScriptDocument
import com.pafoid.skate.editor.systems.DiskConflicts
import com.pafoid.skate.engine.core.EventSystem
import java.io.File
import java.io.IOException
import java.util.WeakHashMap

internal class ScriptDiskSync(
    private val events: EventSystem,
    private val conflicts: DiskConflicts,
    private val write: (ScriptDocument) -> Unit,
    private val onReloaded: (ScriptDocument) -> Unit,
) {
    private val stamps = WeakHashMap<ScriptDocument, Pair<Long, Long>>()
    private var nextPoll = 0.0

    fun poll(documents: List<ScriptDocument>, seconds: Double) {
        if (seconds < nextPoll) return
        nextPoll = seconds + POLL_SECONDS
        for (doc in documents) {
            val disk = runCatching { readIfChanged(doc) }.getOrNull() ?: continue
            if (doc.syncWith(disk) == DiskSync.RELOADED) onReloaded(doc)
        }
    }

    fun save(doc: ScriptDocument, overwrites: String? = null) {
        val disk = try {
            read(doc.file)
        } catch (e: IOException) {
            events.publish(EditorError("error.save_script.title", "${doc.file.absolutePath}: ${e.message}"))
            return
        }
        when (if (disk == null || disk == overwrites) DiskSync.UNCHANGED else doc.syncWith(disk)) {
            DiskSync.CONFLICT -> ask(doc, disk.orEmpty())
            DiskSync.RELOADED -> onReloaded(doc)
            DiskSync.UNCHANGED -> write(doc)
        }
    }

    private fun ask(doc: ScriptDocument, theirs: String) = conflicts.ask(
        DiskConflict(
            doc.file, DiskConflictKind.SCRIPT,
            keepMine = { save(doc, overwrites = theirs) },
            loadTheirs = {
                doc.replaceWith(runCatching { read(doc.file) }.getOrNull() ?: theirs)
                onReloaded(doc)
            },
        ),
    )

    private fun read(file: File): String? = file.takeIf { it.isFile }?.readText()

    private fun readIfChanged(doc: ScriptDocument): String? {
        val now = doc.file.lastModified() to doc.file.length()
        if (now == stamps[doc] && !doc.isConflicting) return null
        return read(doc.file)?.also { stamps[doc] = now }
    }

    private companion object {
        const val POLL_SECONDS = 0.5
    }
}
