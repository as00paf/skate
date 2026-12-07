package com.pafoid.skate.editor.ui.windows.input

import com.pafoid.skate.editor.events.InputSettingsAction
import com.pafoid.skate.engine.input.RumbleProfile
import com.pafoid.skate.engine.input.RumbleProfileProblem
import com.pafoid.skate.engine.input.profile
import com.pafoid.skate.engine.input.rumbleIdProblem
import com.pafoid.skate.engine.input.withProfile
import com.pafoid.skate.engine.input.withoutProfile

/**
 * Key Bindings › Test › Rumble profiles (INP-17): which saved profile is loaded into the tester's [settings], the id
 * typed for it, and the [InputSettingsAction.SetRumbleProfiles] that Save and Delete publish (the handler runs an
 * undoable command and saves the project). Pure; the panel draws it.
 */
class RumbleProfileEditor(
    private val settings: RumbleTestSettings,
    private val publish: (InputSettingsAction.SetRumbleProfiles) -> Unit,
) {
    /** Id of the profile loaded into the tester, or null for unsaved test values. */
    var selected: String? = null
        private set

    /** The id Save writes; edited in the panel's text field. */
    var name: String = ""

    /** Loads profile [id] of [profiles] into the tester, or keeps the values as unsaved ones when [id] is null. */
    fun select(profiles: List<RumbleProfile>, id: String?) {
        val profile = id?.let { profiles.profile(it) }
        selected = profile?.id
        name = profile?.id ?: ""
        profile?.let(settings::load)
    }

    /** Drops the selection when its profile is gone (deleted elsewhere, or a save undone). */
    fun sync(profiles: List<RumbleProfile>) {
        if (selected != null && profiles.profile(selected!!) == null) select(profiles, null)
    }

    /** Why [name] cannot be saved now, or null. */
    fun problem(profiles: List<RumbleProfile>): RumbleProfileProblem? = profiles.rumbleIdProblem(name.trim(), selected)

    /** True when the selected profile differs from the tester's values or id (Save would change something). */
    fun dirty(profiles: List<RumbleProfile>): Boolean {
        val current = selected?.let { profiles.profile(it) } ?: return true
        return current != settings.toProfile(name.trim()).clamped()
    }

    /**
     * Saves the tester's values as [name]: over the selected profile (renaming it when the id changed), else as a new
     * one. Does nothing and returns false while [problem] reports one or nothing changed.
     */
    fun save(profiles: List<RumbleProfile>): Boolean {
        if (problem(profiles) != null || !dirty(profiles)) return false
        val id = name.trim()
        val after = profiles.withProfile(settings.toProfile(id), replacing = selected)
        val key = if (selected == null) "command.rumble_profiles.add" else "command.rumble_profiles.save"
        publish(InputSettingsAction.SetRumbleProfiles(profiles, after, key))
        selected = id
        name = id
        return true
    }

    /** Deletes the selected profile; the tester keeps its values as unsaved ones. False when nothing is selected. */
    fun delete(profiles: List<RumbleProfile>): Boolean {
        val id = selected ?: return false
        publish(InputSettingsAction.SetRumbleProfiles(profiles, profiles.withoutProfile(id), "command.rumble_profiles.delete"))
        selected = null
        name = ""
        return true
    }
}
