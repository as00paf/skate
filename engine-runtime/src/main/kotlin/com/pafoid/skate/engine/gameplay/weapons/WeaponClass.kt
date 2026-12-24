package com.pafoid.skate.engine.gameplay.weapons

/** A group of weapons one key picks from: [action] takes the next carried weapon of the group. */
enum class WeaponSlot(val action: String) {
    PRIMARY("weapon.primary"),
    SIDEARM("weapon.sidearm"),
    HEAVY("weapon.heavy"),
    THROWN("weapon.thrown"),
}

/** What sort of weapon it is, whatever its numbers are. */
enum class WeaponClass(val slot: WeaponSlot) {
    PISTOL(WeaponSlot.SIDEARM),
    SMG(WeaponSlot.PRIMARY),
    RIFLE(WeaponSlot.PRIMARY),
    SHOTGUN(WeaponSlot.PRIMARY),
    SNIPER(WeaponSlot.PRIMARY),
    LAUNCHER(WeaponSlot.HEAVY),

    /** Grenades, bottles and charges. */
    THROWN(WeaponSlot.THROWN),
}
