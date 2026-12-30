package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.input.ActionFiles
import com.pafoid.skate.editor.commands.input.ActionTarget
import com.pafoid.skate.editor.commands.input.BindingOperation
import com.pafoid.skate.editor.commands.input.EditBindingsCommand
import com.pafoid.skate.editor.commands.input.EditProjectActionsCommand
import com.pafoid.skate.editor.commands.input.SetDeadZonesCommand
import com.pafoid.skate.editor.commands.input.SetRumbleProfilesCommand
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ActionMap
import com.pafoid.skate.engine.input.ConflictResolution
import com.pafoid.skate.engine.input.DeadZoneSettings
import com.pafoid.skate.engine.input.InputMappings
import com.pafoid.skate.engine.input.ProjectActionSet
import com.pafoid.skate.engine.input.ProjectActions
import com.pafoid.skate.engine.input.RebindResult
import com.pafoid.skate.engine.input.RumbleProfile
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object InputSettingsOps {
    private fun EditorSession.mappings(): InputMappings =
        project.gameplaySettings?.inputMappings ?: throw OpFailure("The project has no input mappings")

    private fun EditorSession.saveProjectFile() {
        disk.writeProject {
            if (!projects.saveProject()) throw OpFailure(projects.lastError ?: "Could not save the project")
        }
    }

    data class DeadZones(
        val after: DeadZoneSettings,
        val label: String? = null,
        val before: DeadZoneSettings? = null,
        val save: Boolean = true,
    )

    val setDeadZones = object : Operation<DeadZones>(
        "input.setDeadZones", "Gamepad stick and trigger dead zones, response curve, sensitivity and press threshold", OpKind.EDIT,
        listOf(
            OpParam("deadZones", OpParamType.JSON, required = true, doc = "The whole deadZones block, as in the .skateproject file"),
            OpParam("label", OpParamType.STRING, required = false, doc = "The control edited, for the history label"),
        ),
    ) {
        override fun parse(args: OpArgs) = DeadZones(args.decode("deadZones", DeadZoneSettings.serializer()), args.optString("label"))
        override fun run(session: EditorSession, args: DeadZones): OpResult {
            val target = session.mappings().deadZones
            val command = SetDeadZonesCommand(target, args.before ?: target, args.after, args.label)
            if (command.isNoOp) return edited(false)
            if (args.save) session.disk.refuseIfProjectChanged()
            session.execute(command)
            if (args.save) session.saveProjectFile()
            return edited(true)
        }
    }

    data class Rumble(val after: List<RumbleProfile>, val labelKey: String, val before: List<RumbleProfile>? = null)

    val setRumbleProfiles = object : Operation<Rumble>(
        "input.setRumbleProfiles", "The project's rumble profiles (the whole list)", OpKind.EDIT,
        listOf(OpParam("profiles", OpParamType.JSON, required = true, doc = "{\"profiles\": [...]}: the rumble profiles, as in the .skateproject file")),
    ) {
        override fun parse(args: OpArgs): Rumble {
            val value = args.json("profiles")
            val list = (value as? JsonObject)?.get("profiles") ?: value
            val profiles = try {
                Json.decodeFromJsonElement(ListSerializer(RumbleProfile.serializer()), list ?: throw OpFailure("Missing 'profiles'"))
            } catch (e: IllegalArgumentException) {
                throw OpFailure("'profiles' is not valid: ${e.message}")
            }
            return Rumble(profiles, "command.rumble_profiles.save")
        }
        override fun run(session: EditorSession, args: Rumble): OpResult {
            val target = session.mappings()
            val before = args.before ?: target.rumbleProfiles
            if (before == args.after) return edited(false)
            session.disk.refuseIfProjectChanged()
            session.execute(SetRumbleProfilesCommand(target, before, args.after, args.labelKey))
            session.saveProjectFile()
            return edited(true)
        }
    }

    private fun <T> OpArgs.decodeBindings(name: String, serializer: KSerializer<T>): T {
        val value = json(name) ?: throw OpFailure("Missing '$name'")
        return OpTargets.decode(BindingNumbers.resolve(value), name, serializer)
    }

    data class InputTarget(val map: ActionMap, val projectActions: ProjectActions?)

    private fun EditorSession.input(target: InputTarget?): InputTarget = target
        ?: engine.systemManager.getSystem<InputSystem>()?.let { InputTarget(it.actionMap, it.projectActions) }
        ?: throw OpFailure("Key bindings need the engine's input system, which this session does not run")

    private fun EditorSession.writeAsset(path: String, text: String) {
        val dir = projects.getProjectDirectory() ?: throw OpFailure("No project is open")
        val target = File(dir, path)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(text)
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun EditorSession.actionFiles() = object : ActionFiles {
        override fun read(path: String): String? =
            projects.getProjectDirectory()?.let { File(it, path) }?.takeIf { it.isFile }?.readText()

        override fun write(path: String, text: String) = writeAsset(path, text)
    }

    private fun EditorSession.projectEdit(command: EditProjectActionsCommand, mappings: InputMappings): OpResult {
        if (command.isNoOp()) return edited(false)
        val pathBefore = mappings.actionsPath
        if (pathBefore == null) disk.refuseIfProjectChanged()
        execute(command)
        if (mappings.actionsPath != pathBefore) saveProjectFile()
        return edited(true)
    }

    data class BindingEdit(val operation: BindingOperation, val input: InputTarget? = null)

    val editBindings = object : Operation<BindingEdit>(
        "input.editBindings", "Rebinds, removes, clears or resets an action's bindings in the project's binding profile", OpKind.EDIT,
        listOf(
            OpParam("kind", OpParamType.STRING, required = true, doc = "rebind|remove|clear|reset"),
            OpParam("action", OpParamType.STRING, required = true, doc = "Action id, e.g. jump or ui.pause"),
            OpParam("index", OpParamType.INT, required = false, doc = "Binding slot (rebind: omit to add; remove: required)"),
            OpParam("binding", OpParamType.JSON, required = false, doc = "rebind: the binding. ${BindingNumbers.DOC}"),
            OpParam("resolution", OpParamType.STRING, required = false, doc = "rebind conflicts: ${ConflictResolution.entries.joinToString("|")} (default REJECT)"),
        ),
    ) {
        override fun parse(args: OpArgs): BindingEdit {
            val action = args.string("action")
            return BindingEdit(when (args.string("kind").lowercase()) {
                "rebind" -> BindingOperation.Rebind(
                    action, args.optInt("index"), args.decodeBindings("binding", ActionBinding.serializer()),
                    args.optString("resolution")?.let { r -> ConflictResolution.entries.firstOrNull { it.name.equals(r, true) } ?: throw OpFailure("Unknown resolution '$r'") }
                        ?: ConflictResolution.REJECT,
                )
                "remove" -> BindingOperation.Remove(action, args.optInt("index") ?: throw OpFailure("remove requires 'index'"))
                "clear" -> BindingOperation.Clear(action)
                "reset" -> BindingOperation.Reset(listOf(action))
                else -> throw OpFailure("'kind' must be rebind, remove, clear or reset")
            })
        }

        override fun run(session: EditorSession, args: BindingEdit): OpResult {
            val input = session.input(args.input)
            val map = input.map
            val mappings = session.mappings()
            val op = args.operation
            val actions = input.projectActions
            val baked = actions?.let { EditProjectActionsCommand.bake(map, it.current, mappings.bindings.name, op) }
            if (actions != null && baked != null) {
                if (baked.result !is RebindResult.Success) throw OpFailure("Rebind refused: ${baked.result}")
                return session.projectEdit(
                    EditProjectActionsCommand(
                        ActionTarget(map, mappings, actions, session.actionFiles()),
                        baked.set,
                        op.labelKey,
                        op.labelArgs,
                        baked.profile,
                    ),
                    mappings,
                )
            }
            val command = EditBindingsCommand(map, mappings, op)
            if (command.result !is RebindResult.Success) throw OpFailure("Rebind refused: ${command.result}")
            if (command.isNoOp()) return edited(false)
            session.disk.refuseIfProjectChanged()
            session.execute(command)
            session.saveProjectFile()
            return edited(true)
        }
    }

    data class ProjectActionsEdit(
        val after: ProjectActionSet,
        val labelKey: String,
        val labelArgs: List<Any> = emptyList(),
        val input: InputTarget? = null,
    )

    val editProjectActions = object : Operation<ProjectActionsEdit>(
        "input.editProjectActions", "The project's own input actions and contexts (the whole set)", OpKind.EDIT,
        listOf(
            OpParam(
                "actions", OpParamType.JSON, required = true,
                doc = "The whole action set, as in the project's actions asset. ${BindingNumbers.DOC}",
            ),
        ),
    ) {
        override fun parse(args: OpArgs) = ProjectActionsEdit(
            args.decodeBindings("actions", ProjectActionSet.serializer()), "command.project_actions.edit",
        )
        override fun run(session: EditorSession, args: ProjectActionsEdit): OpResult {
            val input = session.input(args.input)
            val actions = input.projectActions ?: throw OpFailure("This session has no project actions")
            val mappings = session.mappings()
            return session.projectEdit(
                EditProjectActionsCommand(
                    ActionTarget(input.map, mappings, actions, session.actionFiles()),
                    args.after,
                    args.labelKey,
                    args.labelArgs,
                ),
                mappings,
            )
        }
    }

    val all: List<Operation<*>> = listOf(setDeadZones, setRumbleProfiles, editBindings, editProjectActions)
}
