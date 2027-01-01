package com.pafoid.skate.engine.render.shader

import com.pafoid.skate.engine.assets.loading.FileCheck

/**
 * The caller recompiles on its GL thread. A change is reported once stable for two polls, so a half-written file is not
 * compiled. [folderSignature] catches new overrides no watched id would see.
 */
class ShaderHotReloader(
    private val intervalMs: Long = 500,
    private val clock: () -> Long = System::currentTimeMillis,
    private val fingerprint: (String) -> String,
    private val folderSignature: () -> String = { "" },
    private val onFolderChanged: () -> Unit = {},
    private val onChanged: (changed: Set<String>) -> Unit,
) {
    private val stamps = HashMap<String, String>()
    private val pending = HashMap<String, String>()
    private val check = FileCheck<Map<String, String>>()
    private var folder: String? = null
    private var lastPoll = Long.MIN_VALUE

    val watched: Set<String> get() = stamps.keys

    /** Ids already watched keep their baseline. */
    fun watch(ids: Collection<String>) {
        for (id in ids) if (id !in stamps) stamps[id] = fingerprint(id)
    }

    fun retain(ids: Set<String>) {
        stamps.keys.retainAll(ids)
        pending.keys.retainAll(ids)
    }

    /**
     * Call once per frame; checks at most every [intervalMs]. [runCheck] may take the look at the files ([fingerprint],
     * [folderSignature] and [onFolderChanged]) to a worker; a later call reports what it found.
     */
    fun poll(runCheck: (() -> Unit) -> Unit = { it() }) {
        val now = clock()
        if (lastPoll == Long.MIN_VALUE || now - lastPoll >= intervalMs) {
            lastPoll = now
            val ids = stamps.keys.toList()
            check.start(runCheck) { look(ids) }
        }
        check.take()?.let(::compare)
    }

    private fun look(ids: List<String>): Map<String, String> {
        val signature = folderSignature()
        if (folder != null && signature != folder) onFolderChanged()
        folder = signature
        return ids.associateWith(fingerprint)
    }

    private fun compare(seen: Map<String, String>) {
        val changed = LinkedHashSet<String>()
        for ((id, current) in seen) {
            val old = stamps[id]
            when {
                old == null || current == old -> pending.remove(id)
                current == pending[id] -> {
                    pending.remove(id)
                    stamps[id] = current
                    changed += id
                }
                else -> pending[id] = current
            }
        }
        if (changed.isNotEmpty()) onChanged(changed)
    }
}
