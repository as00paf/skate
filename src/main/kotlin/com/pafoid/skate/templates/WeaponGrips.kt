package com.pafoid.skate.templates

import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import org.joml.Vector3f

internal object WeaponGrips {
    private val PALM_UP = Vector3f(0f, -35f, -90f)

    fun of(weapon: String): HeldWeaponComponent = when (weapon) {
        WeaponSamples.PISTOL -> pistol()
        WeaponSamples.RIFLE -> long(
            weapon, WeaponClass.RIFLE, Vector3f(-0.018f, 0f, -0.002f), Vector3f(0f, 0.065f, 0.3f),
            sight = Vector3f(0f, 0.146f, 0.12f), magazine = Vector3f(0f, -0.05f, 0.2f),
        ).also { it.mainGripRotation.x = 10f }
        WeaponSamples.SNIPER -> boltAction(weapon)
        WeaponSamples.SHOTGUN -> long(
            weapon, WeaponClass.SHOTGUN, Vector3f(-0.017f, -0.004f, -0.012f), Vector3f(0f, -0.022f, 0.315f),
            sight = Vector3f(0f, 0.072f, 0.3f), magazine = Vector3f(0f, -0.025f, 0.13f),
        ).also { it.mainGripRotation.x = 25f }
        WeaponSamples.SMG -> HeldWeaponComponent(
            weapon, WeaponClass.SMG,
            mainGrip = Vector3f(-0.02f, -0.015f, -0.002f), supportGrip = Vector3f(0.02f, -0.012f, 0.226f),
            sight = Vector3f(0f, 0.121f, 0.1f), magazine = Vector3f(0f, -0.09f, 0.115f),
        )
        WeaponSamples.LAUNCHER -> foregrip(weapon, Vector3f(-0.02f, -0.09f, -0.085f), Vector3f(0.02f, -0.06f, 0.205f))
        WeaponSamples.ROCKET -> foregrip(weapon, Vector3f(-0.02f, -0.1f, -0.09f), Vector3f(0.02f, -0.1f, 0.13f))
        WeaponSamples.C4 -> thrown(weapon, Vector3f(-0.034f, 0f, 0f))
        else -> thrown(weapon, Vector3f(-0.03f, 0f, 0f))
    }

    private fun pistol() = HeldWeaponComponent(
        WeaponSamples.PISTOL, WeaponClass.PISTOL,
        mainGrip = Vector3f(-0.017f, -0.024f, -0.026f), mainGripRotation = Vector3f(8f, 0f, 0f),
        supportGrip = Vector3f(0.034f, -0.036f, -0.004f), supportGripRotation = Vector3f(12f, 0f, 0f),
        sight = Vector3f(0f, 0.081f, -0.005f), magazine = Vector3f(0.01f, -0.06f, -0.01f),
    )

    private fun boltAction(weapon: String) = long(
        weapon, WeaponClass.RIFLE, Vector3f(-0.017f, -0.004f, -0.345f), Vector3f(0f, 0.012f, -0.045f),
        sight = Vector3f(0f, 0.08f, -0.03f), magazine = Vector3f(0f, -0.04f, -0.2f),
    ).also { it.mainGripRotation.x = 25f }

    @Suppress("LongParameterList") // the points of one gun
    private fun long(
        weapon: String, sort: WeaponClass, main: Vector3f, support: Vector3f, sight: Vector3f, magazine: Vector3f,
    ) = HeldWeaponComponent(
        weapon, sort, mainGrip = main, supportGrip = support, supportGripRotation = Vector3f(PALM_UP), sight = sight,
        magazine = magazine,
    )

    private fun foregrip(weapon: String, main: Vector3f, support: Vector3f) = HeldWeaponComponent(
        weapon, WeaponClass.LAUNCHER, mainGrip = main, supportGrip = support,
        sight = Vector3f(0f, 0.115f, 0f), magazine = Vector3f(0.02f, 0f, 0.32f),
    )

    private fun thrown(weapon: String, palm: Vector3f) =
        HeldWeaponComponent(weapon, WeaponClass.THROWN, mainGrip = palm, twoHanded = false)
}
