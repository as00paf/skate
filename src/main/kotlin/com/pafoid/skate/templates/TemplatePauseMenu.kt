package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.camera.FirstPersonLook
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomization
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.PauseMenu

/**
 * The pause menu a template's projects start with: the built-in [entries] ([PauseMenu.HIDEABLE_ENTRIES]) and the game
 * [options] it shows. Written to the new project's `game.settings.json` as hidden entries and options, so the project
 * can change it later in Project Settings, and the export takes it from there.
 */
data class TemplatePauseMenu(val entries: Set<String>, val options: Set<String>) {
    val hiddenEntries: Set<String> get() = PauseMenu.HIDEABLE_ENTRIES.toSet() - entries
    val hiddenOptions: Set<String> get() = KNOWN_OPTIONS - options

    companion object {
        /** Every option the hosts register; an option missing here shows in every template. */
        val KNOWN_OPTIONS = setOf(
            FrameRateOption.OPTION_ID, SkateControls.OPTION_ID, SkateControls.DEVICE_OPTION_ID,
        ) + FollowCameraSettings.OPTION_IDS + FirstPersonLook.OPTION_IDS + SkateCustomization.OPTION_IDS

        private val EVERYWHERE = FirstPersonLook.OPTION_IDS + FrameRateOption.OPTION_ID

        /** No skater: the skate control scheme, input device, camera settings and customization mean nothing. */
        val GENERIC = TemplatePauseMenu(PauseMenu.HIDEABLE_ENTRIES.toSet(), EVERYWHERE.toSet())
        val SKATE = TemplatePauseMenu(PauseMenu.HIDEABLE_ENTRIES.toSet(), KNOWN_OPTIONS)

        /** A short run that starts over: nothing worth a quick save. */
        val ARCADE =
            TemplatePauseMenu(setOf(PauseMenu.RESTART, PauseMenu.LANGUAGE, PauseMenu.VOLUME), EVERYWHERE.toSet())

        val CHASE_CAMERA = ARCADE.copy(
            options = ARCADE.options + FollowCameraSettings.OPTION_IDS - FollowCameraSettings.INVERT_OPTION_ID,
        )
    }
}
