package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.operations.InputSettingsOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.input.RumbleProfile
import com.pafoid.skate.engine.input.RumbleProfileProblem
import com.pafoid.skate.engine.input.profile
import com.pafoid.skate.engine.input.rumbleIdProblem
import com.pafoid.skate.engine.input.withProfile
import com.pafoid.skate.engine.input.withoutProfile

/**
 * Key Bindings › Test › Rumble profiles: which saved profile is loaded into the tester's [settings], the id typed for
 * it, and Save and Delete, which run `input.setRumbleProfiles` (one undo step, saved to the project at once).
 */
class RumbleProfileEditor(
    private val settings: RumbleTestSettings,
    private val run: (InputSettingsOps.Rumble) -> Unit = {
        if (EditorViews.session?.projects?.hasProject() == true) EditorViews.run(InputSettingsOps.setRumbleProfiles, it)
    },
) {
    var selected: String? = null
        private set

    var name: String = ""

    fun select(profiles: List<RumbleProfile>, id: String?) {
        val profile = id?.let { profiles.profile(it) }
        selected = profile?.id
        name = profile?.id ?: ""
        profile?.let(settings::load)
    }

    fun sync(profiles: List<RumbleProfile>) {
        if (selected != null && profiles.profile(selected!!) == null) select(profiles, null)
    }

    fun problem(profiles: List<RumbleProfile>): RumbleProfileProblem? = profiles.rumbleIdProblem(name.trim(), selected)

    fun dirty(profiles: List<RumbleProfile>): Boolean {
        val current = selected?.let { profiles.profile(it) } ?: return true
        return current != settings.toProfile(name.trim()).clamped()
    }

    /**
     * Saves the tester's values as [name]: over the selected profile (renaming it when the id changed), else as a new
     * one.
     */
    fun save(profiles: List<RumbleProfile>): Boolean {
        if (problem(profiles) != null || !dirty(profiles)) return false
        val id = name.trim()
        val after = profiles.withProfile(settings.toProfile(id), replacing = selected)
        val key = if (selected == null) "command.rumble_profiles.add" else "command.rumble_profiles.save"
        run(InputSettingsOps.Rumble(after, key, profiles))
        selected = id
        name = id
        return true
    }

    fun delete(profiles: List<RumbleProfile>): Boolean {
        val id = selected ?: return false
        run(InputSettingsOps.Rumble(profiles.withoutProfile(id), "command.rumble_profiles.delete", profiles))
        selected = null
        name = ""
        return true
    }
}
