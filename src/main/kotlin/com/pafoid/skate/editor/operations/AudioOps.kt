package com.pafoid.skate.editor.operations

import com.pafoid.skate.editor.commands.asOneStep
import com.pafoid.skate.editor.commands.objects.AddAudioComponentCommand
import com.pafoid.skate.editor.commands.objects.AudioComponentSettings
import com.pafoid.skate.editor.commands.objects.EditAudioBusesCommand
import com.pafoid.skate.editor.commands.objects.EditAudioComponentCommand
import com.pafoid.skate.editor.commands.objects.EditReverbZoneCommand
import com.pafoid.skate.editor.commands.objects.ReverbZoneSettings
import com.pafoid.skate.editor.operations.OpTargets.ENTITY
import com.pafoid.skate.editor.operations.OpTargets.SCENE
import com.pafoid.skate.editor.operations.OpTargets.componentRef
import com.pafoid.skate.editor.operations.OpTargets.oneEntity
import com.pafoid.skate.editor.operations.OpTargets.patch
import com.pafoid.skate.editor.operations.OpTargets.patched
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.audio.readSoundImportSettings
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.ReverbZone
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.settings.AudioSettings
import java.io.File

object AudioOps {
    private val FIELDS_DOC = "Field values to change, as entity.get shows them; other fields keep their value"

    data class AddSource(val entities: Ref<List<GameObject>>, val sound: String, val bus: BusId?)

    val addComponentOp = object : Operation<AddSource>(
        "audio.addComponent", "Gives an entity an Audio Source playing a sound, or sets the sound of the one it has", OpKind.EDIT,
        listOf(
            SCENE, ENTITY,
            OpParam("sound", OpParamType.PATH, required = true, doc = "Sound asset path"),
            OpParam("bus", OpParamType.STRING, required = false, doc = "${BusId.entries.joinToString("|")} (default: the sound's import settings)"),
        ),
    ) {
        override fun parse(args: OpArgs): AddSource {
            val bus = args.optString("bus")?.let { name ->
                BusId.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                    ?: throw OpFailure("'bus' must be one of ${BusId.entries.joinToString()}")
            }
            return AddSource(oneEntity(args), args.string("sound"), bus)
        }
        override fun run(session: EditorSession, args: AddSource): OpResult {
            val changed = args.entities.resolve(session).filter { go ->
                val current = go.getComponent<AudioComponent>()
                current?.soundFilePath != args.sound || (args.bus != null && args.bus != current.bus)
            }
            if (changed.isEmpty()) return edited(false)
            val file = File(session.engine.assetsManager.paths.absolute(args.sound))
            val bus = args.bus ?: readSoundImportSettings(file).defaultBus
            val commands = changed.map { AddAudioComponentCommand(it, args.sound, bus) }
            session.execute(commands.asOneStep("command.CompositeCommand.add_sound"))
            return edited(true)
        }
    }

    val editComponent = object : Operation<ComponentEdit<AudioComponent, AudioComponentSettings>>(
        "audio.editComponent", "An Audio Source's settings (clips, bus, volume, looping, 3D attenuation...)", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("fields", OpParamType.JSON, required = true, doc = FIELDS_DOC)),
    ) {
        override fun parse(args: OpArgs): ComponentEdit<AudioComponent, AudioComponentSettings> {
            val fields = patch(args, "fields")
            return ComponentEdit(componentRef(args)) { s, c -> AudioComponentSettings.of(patched(s, c, AudioComponent.serializer(), fields)) }
        }
        override fun run(session: EditorSession, args: ComponentEdit<AudioComponent, AudioComponentSettings>): OpResult {
            val component = args.target.resolve(session)
            val command = EditAudioComponentCommand(component, args.settings(session, component))
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val editReverbZone = object : Operation<ComponentEdit<ReverbZone, ReverbZoneSettings>>(
        "audio.editReverbZone", "A Reverb Zone's preset, radius, priority and levels", OpKind.EDIT,
        listOf(SCENE, ENTITY, OpParam("fields", OpParamType.JSON, required = true, doc = FIELDS_DOC)),
    ) {
        override fun parse(args: OpArgs): ComponentEdit<ReverbZone, ReverbZoneSettings> {
            val fields = patch(args, "fields")
            return ComponentEdit(componentRef(args)) { s, z -> ReverbZoneSettings.of(patched(s, z, ReverbZone.serializer(), fields)) }
        }
        override fun run(session: EditorSession, args: ComponentEdit<ReverbZone, ReverbZoneSettings>): OpResult {
            val zone = args.target.resolve(session)
            val command = EditReverbZoneCommand(zone, args.settings(session, zone))
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val editBuses = object : Operation<AudioSettings>(
        "audio.editBuses", "The project's mixer buses (volumes, mutes); written to the project at once", OpKind.EDIT,
        listOf(OpParam("audio", OpParamType.JSON, required = true, doc = "The project's audio settings, as in the .skateproject file")),
    ) {
        override fun parse(args: OpArgs) = args.decode("audio", AudioSettings.serializer())
        override fun run(session: EditorSession, args: AudioSettings): OpResult {
            val project = session.project
            val command = EditAudioBusesCommand(
                read = { project.gameplaySettings.audio },
                write = { settings ->
                    session.disk.refuseIfProjectChanged()
                    project.gameplaySettings = project.gameplaySettings.copy(audio = settings)
                    session.engine.audioEngine.applyConfig(settings.toConfig())
                    session.disk.writeProject { session.projects.saveProject() }
                },
                settings = args,
            )
            if (command.isNoOp) return edited(false)
            session.execute(command)
            return edited(true)
        }
    }

    val all: List<Operation<*>> = listOf(addComponentOp, editComponent, editReverbZone, editBuses)
}
