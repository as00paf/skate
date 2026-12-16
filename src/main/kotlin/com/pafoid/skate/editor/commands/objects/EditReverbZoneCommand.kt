package com.pafoid.skate.editor.commands.objects

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.audio.ReverbPreset
import com.pafoid.skate.engine.ecs.components.ReverbZone

data class ReverbZoneSettings(
    val preset: ReverbPreset,
    val radius: Float,
    val priority: Int,
    val sendLevel: Float,
    val lowPassGainHF: Float,
) {
    fun validated() = copy(
        radius = radius.coerceAtLeast(0f), sendLevel = sendLevel.coerceIn(0f, 1f), lowPassGainHF = lowPassGainHF.coerceIn(0f, 1f),
    )

    fun applyTo(zone: ReverbZone) {
        zone.preset = preset; zone.radius = radius; zone.priority = priority
        zone.sendLevel = sendLevel; zone.lowPassGainHF = lowPassGainHF
    }

    companion object {
        fun of(z: ReverbZone) = ReverbZoneSettings(z.preset, z.radius, z.priority, z.sendLevel, z.lowPassGainHF)
    }
}

class EditReverbZoneCommand(zone: ReverbZone, settings: ReverbZoneSettings) : SetValueCommand<ReverbZoneSettings>(
    ReverbZoneSettings.of(zone), settings.validated(), { zone.name }, { it.applyTo(zone) },
)
