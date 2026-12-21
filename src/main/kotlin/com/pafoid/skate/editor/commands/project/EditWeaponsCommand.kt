package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.editor.commands.SetValueCommand
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import java.io.File

/** Replaces the game's weapon definitions: writes the `.weapons` file and gives the set to the running library. */
class EditWeaponsCommand(file: File, weapons: WeaponLibrary, before: WeaponSet, after: WeaponSet) :
    SetValueCommand<WeaponSet>(
        before,
        after,
        { file.name },
        { set ->
            file.parentFile?.mkdirs()
            file.writeText(set.encode())
            weapons.define(set)
        },
    )
