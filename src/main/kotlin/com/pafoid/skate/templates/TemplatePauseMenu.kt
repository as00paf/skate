package com.pafoid.skate.templates

import com.pafoid.skate.engine.gameplay.camera.FirstPersonLook
import com.pafoid.skate.engine.gameplay.camera.FollowCameraSettings
import com.pafoid.skate.engine.gameplay.skate.customize.SkateCustomization
import com.pafoid.skate.engine.gameplay.skate.input.SkateControls
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.PauseMenu

data class TemplatePauseMenu(val entries: Set<String>, val options: Set<String>) {
    val hiddenEntries: Set<String> get() = PauseMenu.HIDEABLE_ENTRIES.toSet() - entries
    val hiddenOptions: Set<String> get() = KNOWN_OPTIONS - options

    companion object {
        val KNOWN_OPTIONS = setOf(
            FrameRateOption.OPTION_ID, SkateControls.OPTION_ID, SkateControls.DEVICE_OPTION_ID,
        ) + FollowCameraSettings.OPTION_IDS + FirstPersonLook.OPTION_IDS + SkateCustomization.OPTION_IDS

        private val EVERYWHERE = FirstPersonLook.OPTION_IDS + FrameRateOption.OPTION_ID

        val GENERIC = TemplatePauseMenu(PauseMenu.HIDEABLE_ENTRIES.toSet(), EVERYWHERE.toSet())
        val SKATE = TemplatePauseMenu(PauseMenu.HIDEABLE_ENTRIES.toSet(), KNOWN_OPTIONS)

        val ARCADE = TemplatePauseMenu(
            setOf(PauseMenu.RESTART, PauseMenu.LANGUAGE, PauseMenu.VOLUME, PauseMenu.CAMERA), EVERYWHERE.toSet(),
        )

        val CHASE_CAMERA = ARCADE.copy(
            options = ARCADE.options + FollowCameraSettings.OPTION_IDS - FollowCameraSettings.INVERT_OPTION_ID,
        )
    }
}
