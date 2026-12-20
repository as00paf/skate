package com.pafoid.skate.editor.events

import com.pafoid.skate.engine.events.Event
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet

/** Weapons window requests, run by WeaponActionHandler. */
sealed class WeaponAction(eventName: String) : Event(eventName) {
    data class Define(val set: WeaponSet) : WeaponAction("weapon.define")
}
