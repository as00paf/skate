package com.pafoid.skate.editor.commands.project

import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import java.io.File

class EditWeaponsCommand(file: File, weapons: WeaponLibrary, before: WeaponSet, after: WeaponSet) :
    EditDataFileCommand<WeaponSet>(
        file,
        before,
        after,
        { target, set -> target.writeText(set.encode()) },
        weapons::define,
    )
