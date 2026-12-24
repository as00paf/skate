package com.pafoid.skate.engine.animation.hold

import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import org.joml.Matrix4f
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeaponHoldTest {
    private val body = HeldBody()
    private val gun = HeldGrips(
        main = PalmGrip(Vector3f(-0.02f, -0.03f, -0.1f)),
        support = PalmGrip(Vector3f(0.02f, -0.02f, 0.12f)),
        sight = Vector3f(0f, 0.08f, 0f),
        magazine = Vector3f(0f, -0.08f, 0f),
    )

    private fun held(sort: WeaponClass, firstPerson: Boolean) =
        HoldInput(HoldStyle.of(sort), gun, firstPerson, key = sort.name)

    @Test
    fun Hands_StayOnTheGrips_ThroughAimRecoilAndReload_InEveryClassAndView() {
        for (sort in WeaponClass.entries) for (firstPerson in listOf(true, false)) {
            val body = HeldBody()
            val input = held(sort, firstPerson)
            body.run(0.6f, input)
            var worst = 0f
            fun step(now: HoldInput) {
                body.step(now)
                worst = maxOf(worst, body.offGrip())
            }
            repeat(30) { step(input.copy(raised = it / 30f)) }
            step(input.copy(raised = 1f, shot = 1.5f))
            repeat(20) { step(input.copy(raised = 1f)) }
            repeat(90) { step(input.copy(reload = it / 90f)) }
            repeat(30) { step(input) }
            assertTrue(worst < 0.02f, "$sort, first person $firstPerson: $worst m off")
        }
    }

    @Test
    fun Palm_IsInTheHand_BetweenTheWristAndTheKnuckles() {
        body.run(0.6f, held(WeaponClass.RIFLE, firstPerson = true))
        for ((side, bone) in listOf(CarrySide.RIGHT to "RightHand", CarrySide.LEFT to "LeftHand")) {
            val wrist = body.bone(bone)
            val knuckles = body.bone("${bone}Middle1")
            val middle = Vector3f(wrist).lerp(knuckles, 0.7f)
            assertTrue(body.palm(side).distance(middle) < 0.04f, "$side")
        }
    }

    @Test
    fun Pitch_TurnsTheObjectUpAndDown_WithTheHandsOnIt() {
        val input = held(WeaponClass.RIFLE, firstPerson = false).copy(raised = 1f)
        for (pitch in listOf(-40f, 40f)) {
            body.run(1f, input.copy(aimPitch = pitch))
            val points = body.hold.placed.transformDirection(Vector3f(0f, 0f, 1f))
            assertEquals(-pitch, Math.toDegrees(kotlin.math.asin(points.y).toDouble()).toFloat(), 1f)
            assertTrue(body.offGrip() < 0.02f, "at $pitch: ${body.offGrip()}")
        }
    }

    @Test
    fun ObjectOutOfReach_ComesToTheHands() {
        body.hold.weight = 1f
        body.hold.supportWeight = 1f
        body.hold.main = gun.main
        body.hold.support = requireNotNull(gun.support)
        body.hold.position.set(0f, 0f, 3f)
        body.hold.apply(HeldBody.SKELETON, body.component.pose.localTransforms)
        val at = body.hold.placed.getTranslation(Vector3f())
        assertTrue(at.z < 0.9f, "$at")
    }

    @Test
    fun NoWeight_OrNoHumanoidArms_LeavesThePoseAlone() {
        val before = body.component.pose.localTransforms.map { Matrix4f(it) }
        assertFalse(body.hold.apply(HeldBody.SKELETON, body.component.pose.localTransforms))
        assertEquals(before, body.component.pose.localTransforms.toList())
        val box = arrayOf(Matrix4f())
        body.hold.weight = 1f
        assertFalse(body.hold.apply(Skeleton(Bone(0, "root"), 1), box))
        assertEquals(Matrix4f(), box.single())
    }

    @Test
    fun LimpHand_CarriesTheObject() {
        body.run(0.6f, held(WeaponClass.PISTOL, firstPerson = false))
        val hand = HeldBody.SKELETON.getAllBones().first { it.name.endsWith("RightHand") }.index
        body.component.pose.globalTransforms[hand].translateLocal(0f, -0.5f, 0f)
        body.hold.followHand(HeldBody.SKELETON, body.component.pose.globalTransforms)
        assertTrue(body.palm(CarrySide.RIGHT).distance(body.hold.main.on(body.hold.placed).position) < 1e-3f)
    }

    @Test
    fun ArmsOnly_ShrinksEveryOtherBonesSkin() {
        body.run(0.1f, held(WeaponClass.PISTOL, firstPerson = true))
        ArmsOnly.hideRest(body.component)
        val bones = HeldBody.SKELETON.getAllBones().associateBy { it.name.substringAfterLast('_') }
        fun size(bone: String) =
            body.component.matrixPalette[requireNotNull(bones[bone]).index].getScale(Vector3f()).length()
        listOf("Head", "Spine2", "Hips", "LeftFoot").forEach { assertEquals(0f, size(it), it) }
        listOf("RightArm", "LeftForeArm", "LeftHandIndex1").forEach { assertTrue(size(it) > 0f, it) }
    }
}
