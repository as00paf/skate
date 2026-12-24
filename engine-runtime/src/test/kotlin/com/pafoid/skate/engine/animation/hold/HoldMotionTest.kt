package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class HoldMotionTest {
    private val body = HeldBody()
    private val eye = requireNotNull(body.hold.restEye(HeldBody.SKELETON))

    private fun held(sort: WeaponClass, firstPerson: Boolean = true) =
        HoldInput(HoldStyle.of(sort), firstPerson = firstPerson, key = sort.name)

    private fun barrel() = body.hold.placed.transformDirection(Vector3f(0f, 0f, 1f))

    @Test
    fun Aimed_TheSightIsStraightAheadOfTheEye_AndTheBarrelLevel() {
        for (sort in WeaponClass.entries - WeaponClass.THROWN) {
            val input = held(sort).copy(raised = 1f)
            body.run(0.8f, input)
            val sight = body.hold.placed.transformPosition(Vector3f(input.grips.sight)).sub(eye)
            assertEquals(0f, sight.x, 0.003f, "$sort")
            assertEquals(0f, sight.y, 0.003f, "$sort")
            assertTrue(sight.z > 0.15f, "$sort: ${sight.z}")
            assertTrue(Math.toDegrees(barrel().angle(Vector3f(0f, 0f, 1f)).toDouble()) < 0.5, "$sort")
        }
    }

    @Test
    fun AtTheHip_TheBarrelStillPointsNearTheCrosshair() {
        for (sort in WeaponClass.entries - WeaponClass.THROWN) {
            body.run(0.8f, held(sort))
            assertTrue(Math.toDegrees(barrel().angle(Vector3f(0f, 0f, 1f)).toDouble()) < 10, "$sort")
        }
    }

    @Test
    fun AnotherClass_ChangesThePose_InBothViews() {
        for (firstPerson in listOf(true, false)) {
            val wrists = WeaponClass.entries.associateWith { sort ->
                HeldBody().run { run(1f, held(sort, firstPerson)); bone("RightHand") }
            }
            val same = listOf(WeaponClass.PISTOL, WeaponClass.RIFLE, WeaponClass.THROWN, WeaponClass.LAUNCHER)
            for (a in same) for (b in same - a) {
                val apart = wrists.getValue(a).distance(wrists.getValue(b))
                assertTrue(apart > 0.02f, "$a and $b, first person $firstPerson: $apart")
            }
        }
    }

    @Test
    fun EmptyHands_AreFistsInGuardInFirstPerson_AndTheAnimationsOwnFromOutside() {
        body.run(0.5f, HoldInput(firstPerson = true))
        assertEquals(HandShape.FIST, body.hold.mainShape)
        assertEquals(HandShape.FIST, body.hold.supportShape)
        val right = body.bone("RightHand").sub(eye)
        val left = body.bone("LeftHand").sub(eye)
        assertTrue(right.x < -0.05f && left.x > 0.05f, "$right $left")
        body.run(0.5f, HoldInput(firstPerson = false))
        assertEquals(0f, body.hold.weight)
    }

    @Test
    fun Punches_AlternateTheFists() {
        val idle = HoldInput(firstPerson = true)
        body.run(0.5f, idle)
        val rest = listOf("RightHand", "LeftHand").associateWith { body.bone(it).z }
        fun reach(): Map<String, Float> {
            val most = HashMap<String, Float>()
            body.step(idle.copy(punch = true))
            repeat(20) {
                body.step(idle)
                rest.forEach { (hand, z) -> most.merge(hand, body.bone(hand).z - z, ::maxOf) }
            }
            return most
        }
        val first = reach()
        val second = reach()
        assertNotEquals(first.maxBy { it.value }.key, second.maxBy { it.value }.key)
        assertTrue(first.values.max() > 0.08f && second.values.max() > 0.08f, "$first $second")
    }

    @Test
    fun Shot_KicksBackAndSettles() {
        val input = held(WeaponClass.PISTOL)
        body.run(0.8f, input)
        val rest = body.hold.placed.getTranslation(Vector3f())
        body.step(input.copy(shot = 1f))
        val kicked = body.hold.placed.getTranslation(Vector3f())
        assertTrue(kicked.z < rest.z - 0.02f, "$rest $kicked")
        assertTrue(barrel().y > 0.03f)
        body.run(0.8f, input)
        assertTrue(body.hold.placed.getTranslation(Vector3f()).distance(rest) < 1e-3f)
    }

    @Test
    fun Reload_SendsTheLeftHandToTheMagazineAndBack() {
        val input = held(WeaponClass.RIFLE)
        body.run(0.8f, input)
        val rest = Vector3f(body.hold.support.position)
        var nearest = Float.MAX_VALUE
        repeat(90) {
            body.step(input.copy(reload = it / 90f))
            nearest = minOf(nearest, body.hold.support.position.distance(input.grips.magazine))
        }
        assertTrue(nearest < 0.02f, "$nearest m from the magazine")
        body.run(0.5f, input)
        assertTrue(body.hold.support.position.distance(rest) < 1e-3f)
    }

    @Test
    fun Throw_EmptiesTheHand_UntilTheNextOneIsReady() {
        val input = held(WeaponClass.THROWN)
        body.run(0.8f, input)
        assertTrue(body.motion.objectShown)
        val rest = body.bone("RightHand")
        body.step(input.copy(shot = 1f, loaded = false))
        assertFalse(body.motion.objectShown)
        body.run(0.15f, input.copy(loaded = false))
        assertTrue(body.bone("RightHand").z > rest.z + 0.05f, "follows through")
        body.run(1f, input.copy(loaded = false))
        assertFalse(body.motion.objectShown)
        body.run(0.5f, input)
        assertTrue(body.motion.objectShown)
        assertTrue(body.bone("RightHand").distance(rest) < 5e-3f)
    }

    @Test
    fun Stowed_TheWeaponLeavesTheHandsOfABodySeenFromOutside() {
        val input = held(WeaponClass.RIFLE, firstPerson = false)
        body.run(1f, input)
        assertEquals(1f, body.hold.weight)
        body.run(1f, input.copy(stowed = true))
        assertEquals(0f, body.hold.weight)
    }
}
