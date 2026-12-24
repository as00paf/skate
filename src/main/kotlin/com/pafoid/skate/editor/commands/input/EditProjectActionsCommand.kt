package com.pafoid.skate.editor.commands.input

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.editor.commands.KeepsChangedFiles
import com.pafoid.skate.editor.commands.KeyedCommand
import com.pafoid.skate.editor.commands.ReportsFailure
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ActionOrigin
import com.pafoid.skate.engine.input.BindingLayer
import com.pafoid.skate.engine.input.BindingProfile
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.input.RebindResult
import java.io.File

interface ActionFiles {
    fun read(path: String): String?
    fun write(path: String, text: String)
}

class ActionTarget(val map: ActionMap, val mappings: InputMappings, val actions: ProjectActions, val files: ActionFiles)

class EditProjectActionsCommand(
    target: ActionTarget,
    private val after: ProjectActionSet,
    override val displayNameKey: String,
    override val displayNameArgs: List<Any> = emptyList(),
    afterProfile: BindingProfile? = null,
) : Command, KeyedCommand, ReportsFailure, KeepsChangedFiles {
    private val map = target.map
    private val mappings = target.mappings
    private val actions = target.actions
    private val files = target.files
    private val before: ProjectActionSet = actions.current
    private val beforeProfile: BindingProfile = mappings.bindings
    private val afterProfile: BindingProfile = afterProfile ?: beforeProfile
    private val beforePath: String? = mappings.actionsPath
    private val afterPath: String = beforePath ?: ProjectActionSet.DEFAULT_PATH

    private var failure: String? = null
    private var written: String? = null
    private var kept = false

    override val keptFiles: List<File> get() = if (kept) listOf(File(afterPath)) else emptyList()

    fun isNoOp(): Boolean = after == before && afterProfile == beforeProfile && beforePath != null

    override fun execute() {
        if (kept && files.read(afterPath) != null) return
        kept = false
        restore(afterPath, after, afterProfile)
        written = files.read(afterPath)
    }

    override fun undo() {
        val current = files.read(afterPath)
        kept = current != null && current != written
        if (!kept) restore(beforePath, before, beforeProfile)
    }

    private fun restore(path: String?, set: ProjectActionSet, profile: BindingProfile) {
        failure = null
        if (path != null) {
            try {
                files.write(path, set.toJson())
            } catch (e: Exception) {
                failure = "$path: ${e.message ?: e.javaClass.simpleName}"
                return
            }
        }
        mappings.actionsPath = path
        actions.apply(set)
        map.loadProfile(profile)
        mappings.bindings = profile
    }

    override fun wasSuccessful(): Boolean = failure == null
    override fun getFailureReason(): String? = failure
    override val errorTitleKey: String get() = "error.project_actions.save.title"

    override fun getDisplayName(): String = displayNameKey
    override fun getTargetName(): String = "window.keybindings"

    companion object {
        fun bake(map: ActionMap, set: ProjectActionSet, profileName: String, operation: BindingOperation): Baked? {
            val scratch = map.copy()
            val result = operation.apply(scratch)
            val projectIds = map.definitions().filter { it.origin == ActionOrigin.PROJECT }.map { it.id }.toSet()
            if (result !is RebindResult.Success) return if (operation.touches(projectIds)) Baked(result, set, null) else null
            val changed = projectIds.filter { scratch.bindings(it) != map.bindings(it, BindingLayer.PROJECT) }
            if (changed.isEmpty()) return null
            val baked = changed.fold(set) { s, id -> s.action(id)?.let { s.withAction(it.copy(defaults = scratch.bindings(id))) } ?: s }
            val profile = scratch.toProfile(operation.profileName(profileName))
            return Baked(result, baked, profile.copy(overrides = profile.overrides.filterKeys { it !in projectIds }))
        }

        private fun BindingOperation.touches(ids: Set<String>): Boolean = when (this) {
            is BindingOperation.Rebind -> id in ids
            is BindingOperation.Remove -> id in ids
            is BindingOperation.Clear -> id in ids
            else -> false
        }
    }

    data class Baked(val result: RebindResult, val set: ProjectActionSet, val profile: BindingProfile?)
}
