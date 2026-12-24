package com.pafoid.skate.editor.systems

import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.ecs.Scene

enum class UnsavedKind(val key: String) {
    SCENE("scene"),
    ANIMATION_CLIP("animation_clip"),
    ANIMATOR_CONTROLLER("animator_controller"),
    SCRIPT("script"),
    PROJECT("project"),
}

class UnsavedAsset(
    val kind: UnsavedKind,
    val id: String,
    val name: String,
    val save: () -> Unit,
    val discard: () -> Unit = {},
)

class UnsavedAssetRegistry {
    private val sources = ArrayList<() -> List<UnsavedAsset>>()

    fun register(source: () -> List<UnsavedAsset>): () -> Unit {
        sources += source
        return { sources.remove(source) }
    }

    fun unsaved(): List<UnsavedAsset> =
        sources.flatMap { runCatching(it).getOrDefault(emptyList()) }
            .distinctBy { it.kind to it.id }
            .sortedWith(compareBy({ it.kind.ordinal }, { it.name.lowercase() }))

    val hasUnsaved: Boolean get() = unsaved().isNotEmpty()

    fun saveAll(): List<UnsavedAsset> {
        unsaved().forEach { runCatching(it.save) }
        return unsaved()
    }

    fun discardAll() = unsaved().forEach { runCatching(it.discard) }
}

enum class CloseTarget { PROJECT, EDITOR, EXPORT, SCENES }

class CloseGuard(
    private val registry: UnsavedAssetRegistry,
    private val isWriting: () -> Boolean = { false },
    private val afterWrites: (() -> Unit) -> Unit = { it() },
) {
    var pending: CloseTarget? = null; private set
    var failed: List<UnsavedAsset> = emptyList(); private set
    private var proceed: (() -> Unit)? = null
    private var beingSaved: List<UnsavedAsset>? = null

    val saving: Boolean get() = beingSaved != null

    var waitsForWrites = false
        private set

    val mayLoseChanges: Boolean get() = isWriting() || unsaved().isNotEmpty()

    fun unsaved(): List<UnsavedAsset> = beingSaved ?: registry.unsaved().askedFor(pending)

    fun request(target: CloseTarget, close: () -> Unit): Boolean {
        if (target == CloseTarget.EXPORT) return ask(target, close)
        var closed = false
        if (!waitsForWrites) EditorViews.play.afterStop { closed = askOnceWritten(target, close) }
        return closed
    }

    private fun askOnceWritten(target: CloseTarget, close: () -> Unit): Boolean {
        if (saving || !isWriting()) return ask(target, close)
        waitsForWrites = true
        afterWrites {
            waitsForWrites = false
            request(target, close)
        }
        return false
    }

    private fun ask(target: CloseTarget, close: () -> Unit): Boolean {
        val nothingToAsk = !saving && registry.unsaved().askedFor(target).isEmpty()
        if (nothingToAsk) {
            close()
        } else if (!saving) {
            pending = target
            proceed = close
            failed = emptyList()
        }
        return nothingToAsk
    }

    fun saveAll(): Boolean {
        if (pending == null || saving) return false
        beingSaved = unsaved()
        registry.saveAll()
        afterWrites {
            beingSaved = null
            failed = unsaved()
            if (failed.isEmpty()) finish()
        }
        return pending == null
    }

    fun discard() {
        if (pending == null || saving) return
        if (pending != CloseTarget.EXPORT) registry.discardAll()
        finish()
    }

    fun cancel() {
        if (saving) return
        pending = null
        proceed = null
        failed = emptyList()
    }

    private fun finish() {
        val close = proceed
        cancel()
        close?.invoke()
    }

    private fun List<UnsavedAsset>.askedFor(target: CloseTarget?): List<UnsavedAsset> =
        if (target == CloseTarget.EXPORT) filter { it.kind != UnsavedKind.PROJECT } else this
}

object UnsavedProject {
    fun source(name: () -> String?, dirty: () -> Boolean, save: () -> Unit, discard: () -> Unit): () -> List<UnsavedAsset> = {
        val project = name()
        if (project == null || !dirty()) emptyList()
        else listOf(UnsavedAsset(UnsavedKind.PROJECT, "project:$project", project, save = save, discard = discard))
    }
}

object UnsavedScenes {
    fun source(
        openScenes: () -> List<Scene>,
        label: (Scene) -> String,
        save: (Scene) -> Unit,
    ): () -> List<UnsavedAsset> = {
        openScenes().filter { it.isDirty }.map { scene ->
            val file = scene.prefabSource?.file ?: scene.sourceFile
            UnsavedAsset(
                UnsavedKind.SCENE, file?.absoluteFile?.normalize()?.path ?: scene.name, label(scene),
                save = { save(scene) }, discard = { scene.isDirty = false },
            )
        }
    }
}
