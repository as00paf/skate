package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.Command
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.audio.BusId
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.removeComponent

class AddAudioComponentCommand(
    private val gameObject: GameObject,
    private val soundPath: String,
    /** The sound's default bus from its import settings (AUD-14); null keeps the component's bus. */
    private val bus: BusId? = null,
) : Command {
    private var createdComponent: AudioComponent? = null
    private var oldSoundPath: String = ""
    private var oldBus: BusId = BusId.SFX
    private var hadAudioComponent: Boolean = false

    override fun execute() {
        var audioComponent = gameObject.getComponent<AudioComponent>()
        hadAudioComponent = audioComponent != null
        oldSoundPath = audioComponent?.soundFilePath ?: ""
        oldBus = audioComponent?.bus ?: BusId.SFX
        if (audioComponent == null) {
            audioComponent = AudioComponent()
            gameObject.addComponent(audioComponent)
            createdComponent = audioComponent
        }
        audioComponent.soundFilePath = soundPath
        bus?.let { audioComponent.bus = it }
    }

    override fun undo() {
        if (!hadAudioComponent) {
            val created = createdComponent ?: return
            gameObject.removeComponent(created)
        } else {
            val audioComponent = gameObject.getComponent<AudioComponent>()
            audioComponent?.let {
                it.soundFilePath = oldSoundPath
                it.bus = oldBus
            }
        }
    }

    override fun getDisplayName(): String = "Add Audio Component"
    override fun getTargetName(): String? = gameObject.name
}
