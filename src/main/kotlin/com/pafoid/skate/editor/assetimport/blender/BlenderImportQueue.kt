package com.pafoid.skate.editor.assetimport.blender

import java.io.File

/** How one queued import ended (main thread). */
sealed interface BlenderImportOutcome {
    val blend: File

    data class Imported(val result: BlenderImportResult) : BlenderImportOutcome {
        override val blend: File get() = result.blend
    }

    data class UpToDate(override val blend: File) : BlenderImportOutcome

    data class Failed(override val blend: File, val reason: String, val log: String = "") : BlenderImportOutcome
}

/** Runs `.blend` imports: [convert] on an IO worker, [apply] on the main thread. */
class BlenderImportQueue(
    private val io: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val convert: (File, Boolean) -> BlenderConversion,
    private val apply: (BlenderConversion.Converted) -> BlenderImportResult,
    private val onOutcome: (BlenderImportOutcome) -> Unit,
    private val maxJobs: Int = 2,
) {
    private val running = LinkedHashSet<File>()
    private val followUps = LinkedHashMap<File, Boolean>()
    private val waiting = LinkedHashMap<File, Boolean>()

    val busy: Boolean get() = running.isNotEmpty() || waiting.isNotEmpty()

    fun isImporting(blend: File): Boolean = key(blend) in running

    fun request(blend: File, force: Boolean = false) {
        val key = key(blend)
        when {
            key in running -> followUps[key] = force || followUps[key] == true
            key in waiting -> waiting[key] = force || waiting[key] == true
            running.size >= maxJobs -> waiting[key] = force
            else -> start(key, force)
        }
    }

    private fun start(blend: File, force: Boolean) {
        running += blend
        io {
            val conversion = try {
                convert(blend, force)
            } catch (e: Exception) {
                BlenderConversion.Failed(blend, e.message ?: e.javaClass.simpleName)
            }
            main { finish(blend, conversion) }
        }
    }

    private fun finish(blend: File, conversion: BlenderConversion) {
        val outcome = when (conversion) {
            is BlenderConversion.UpToDate -> BlenderImportOutcome.UpToDate(blend)
            is BlenderConversion.Failed -> BlenderImportOutcome.Failed(blend, conversion.reason, conversion.log)
            is BlenderConversion.Converted -> try {
                BlenderImportOutcome.Imported(apply(conversion))
            } catch (e: Exception) {
                BlenderImportOutcome.Failed(blend, "Could not copy the import into the project: ${e.message}")
            }
        }
        running -= blend
        onOutcome(outcome)
        followUps.remove(blend)?.let { force -> request(blend, force) }
        while (running.size < maxJobs && waiting.isNotEmpty()) {
            val next = waiting.entries.first()
            waiting.remove(next.key)
            start(next.key, next.value)
        }
    }

    private fun key(blend: File): File = blend.absoluteFile.normalize()
}

class BlendWatch {
    data class Stamp(val modified: Long, val length: Long)

    private val accepted = HashMap<File, Stamp>()
    private val pending = HashMap<File, Stamp>()

    fun observe(current: Map<File, Stamp>): List<File> {
        accepted.keys.retainAll(current.keys)
        pending.keys.retainAll(current.keys)
        val ready = ArrayList<File>()
        for ((file, stamp) in current) {
            when {
                accepted[file] == stamp -> pending.remove(file)
                pending[file] == stamp -> {
                    accepted[file] = stamp
                    pending.remove(file)
                    ready += file
                }
                else -> pending[file] = stamp
            }
        }
        return ready.sortedBy { it.path }
    }

    fun seed(current: Map<File, Stamp>) {
        accepted.clear()
        pending.clear()
        accepted.putAll(current)
    }

    fun clear() {
        accepted.clear()
        pending.clear()
    }

    companion object {
        /** `.blend` files under [root] (hidden folders and Blender's side files skipped). Blocking: IO worker. */
        fun scan(root: File): Map<File, Stamp> {
            if (!root.isDirectory) return emptyMap()
            return root.walkTopDown()
                .onEnter { it == root || !it.name.startsWith(".") }
                .filter { it.isFile && BlenderOutputs.isBlend(it) && !BlenderOutputs.isBlenderSideFile(it) }
                .associate { it.absoluteFile.normalize() to Stamp(it.lastModified(), it.length()) }
        }
    }
}
