package com.pafoid.skate.editor.systems

import com.pafoid.skate.engine.ecs.Scene

enum class UnsavedKind(val key: String) {
    SCENE("scene"),
    ANIMATION_CLIP("animation_clip"),
    ANIMATOR_CONTROLLER("animator_controller"),
    PROJECT("project"),
}

class UnsavedAsset(
    val kind: UnsavedKind,
    val id: String,
    val name: String,
    val save: () -> Unit,
    val discard: () -> Unit = {},
)

/**
 * Dirty-document registry: every back end that keeps documents open in the editor (scenes, animation clips, animator
 * controllers...) registers a source listing its unsaved ones.
 */
class UnsavedAssetRegistry {
    private val sources = ArrayList<() -> List<UnsavedAsset>>()

    fun register(source: () -> List<UnsavedAsset>): () -> Unit {
        sources += source
        return { sources.remove(source) }
    }

    /** Every unsaved document, grouped by kind (scenes first), then by name. A failing source lists nothing. */
    fun unsaved(): List<UnsavedAsset> =
        sources.flatMap { runCatching(it).getOrDefault(emptyList()) }
            .distinctBy { it.kind to it.id }
            .sortedWith(compareBy({ it.kind.ordinal }, { it.name.lowercase() }))

    val hasUnsaved: Boolean get() = unsaved().isNotEmpty()

    /**
     * Saves every unsaved document, then returns what is still unsaved: failed or refused saves (a scene while
     * playing).
     */
    fun saveAll(): List<UnsavedAsset> {
        unsaved().forEach { runCatching(it.save) }
        return unsaved()
    }

    fun discardAll() = unsaved().forEach { runCatching(it.discard) }
}

enum class CloseTarget { PROJECT, EDITOR }

class CloseGuard(private val registry: UnsavedAssetRegistry) {
    var pending: CloseTarget? = null; private set
    var failed: List<UnsavedAsset> = emptyList(); private set
    private var proceed: (() -> Unit)? = null

    fun unsaved(): List<UnsavedAsset> = registry.unsaved()

    fun request(target: CloseTarget, close: () -> Unit): Boolean {
        if (!registry.hasUnsaved) { close(); return true }
        // A second request (Quit while a Close Project prompt is up) takes over the pending one.
        pending = target
        proceed = close
        failed = emptyList()
        return false
    }

    fun saveAll(): Boolean {
        if (pending == null) return false
        failed = registry.saveAll()
        if (failed.isNotEmpty()) return false
        finish()
        return true
    }

    fun discard() {
        if (pending == null) return
        registry.discardAll()
        finish()
    }

    fun cancel() {
        pending = null
        proceed = null
        failed = emptyList()
    }

    private fun finish() {
        val close = proceed
        cancel()
        close?.invoke()
    }
}

object UnsavedProject {
    /**
     * The project named [name] while [dirty]; Save runs [save], Discard runs [discard] (the edits stay in the editor
     * but are no longer listed; closing the project does not write them).
     */
    fun source(name: () -> String?, dirty: () -> Boolean, save: () -> Unit, discard: () -> Unit): () -> List<UnsavedAsset> = {
        val project = name()
        if (project == null || !dirty()) emptyList()
        else listOf(UnsavedAsset(UnsavedKind.PROJECT, "project:$project", project, save = save, discard = discard))
    }
}

object UnsavedScenes {
    fun source(openScenes: () -> List<Scene>, save: (Scene) -> Unit): () -> List<UnsavedAsset> = {
        openScenes().filter { it.isDirty }.map { scene ->
            UnsavedAsset(UnsavedKind.SCENE, "scene:${scene.name}", scene.name, save = { save(scene) }, discard = { scene.isDirty = false })
        }
    }
}
