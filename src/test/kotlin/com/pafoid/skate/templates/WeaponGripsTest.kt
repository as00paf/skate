package com.pafoid.skate.templates

import com.pafoid.skate.engine.animation.hold.HoldInput
import com.pafoid.skate.engine.animation.hold.HoldMotion
import com.pafoid.skate.engine.animation.hold.HoldStyle
import com.pafoid.skate.engine.animation.hold.WeaponHold
import com.pafoid.skate.engine.animation.ik.CarrySide
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.assets.loaders.AssimpLoader
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.utils.SkeletonMath
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class WeaponGripsTest {
    private val vao = RepoSkaterAssets.keepingVao()
    private val loader = AssimpLoader(mockk(relaxed = true), vao)
    private val skeleton = requireNotNull(loader.loadModel("assets/Models/james.glb").skeleton)

    private inner class Shooter(weapon: WeaponDefinition, firstPerson: Boolean) {
        private val hold = WeaponHold()
        private val motion = HoldMotion()
        private val body = SkeletonComponent(SkeletonPose(skeleton))
        private val style = HoldStyle.of(weapon.weaponClass)
        val input = HoldInput(style, WeaponGrips.of(weapon.id).grips(), firstPerson, key = weapon.id)
        var worst = 0f

        fun step(now: HoldInput) {
            motion.update(1 / 60f, now, hold)
            skeleton.getAllBones().filter { it.index in body.pose.localTransforms.indices }
                .forEach { body.pose.localTransforms[it.index].set(it.bindLocalTransform) }
            hold.apply(skeleton, body.pose.localTransforms)
            SkeletonMath.buildSkinMatrices(body.pose, body.matrixPalette)
            worst = maxOf(worst, off(CarrySide.RIGHT))
            if (hold.supportWeight > 0f) worst = maxOf(worst, off(CarrySide.LEFT))
        }

        private fun off(side: CarrySide): Float {
            val grip = if (side == CarrySide.RIGHT) hold.main else hold.support
            val palm = requireNotNull(hold.palm(skeleton, body.pose.globalTransforms, side))
            return palm.position.distance(grip.on(hold.placed).position)
        }
    }

    @Test
    fun EveryWeapon_HandsStayWithinTwoCentimetres_ThroughAimRecoilAndReload() {
        for (weapon in WeaponSamples.weaponSet().weapons) for (firstPerson in listOf(true, false)) {
            Shooter(weapon, firstPerson).run {
                repeat(40) { step(input) }
                worst = 0f
                repeat(30) { step(input.copy(raised = it / 30f)) }
                step(input.copy(raised = 1f, shot = 1.6f))
                repeat(20) { step(input.copy(raised = 1f)) }
                repeat(100) { step(input.copy(reload = it / 100f)) }
                repeat(30) { step(input) }
                assertTrue(worst < 0.02f, "${weapon.id}, first person $firstPerson: $worst m")
            }
        }
    }

    @Test
    fun EveryWeapon_HasAModel_WithItsGripsOnIt(@TempDir project: File) {
        WeaponModels.write(project)
        for (weapon in WeaponSamples.weaponSet().weapons) {
            val path = requireNotNull(WeaponModels.model("Assets/", weapon.id)?.path)
            val points = loader.loadModel(File(project, path).path).mesh.flatMap { it.vertices.toList().chunked(3) }
                .map { (x, y, z) -> Vector3f(x, y, z) }
            val grips = WeaponGrips.of(weapon.id).grips()
            for (grip in listOfNotNull(grips.main, grips.support)) {
                val low = points.reduce { a, b -> Vector3f(a).min(b) }.sub(SLACK, SLACK, SLACK)
                val high = points.reduce { a, b -> Vector3f(a).max(b) }.add(SLACK, SLACK, SLACK)
                val at = grip.position
                val inside = (0..2).all { at[it] in low[it]..high[it] }
                assertTrue(inside, "${weapon.id}: $at outside $low..$high")
            }
            assertEquals(weapon.id, WeaponGrips.of(weapon.id).weaponId)
        }
    }

    private companion object {
        const val SLACK = 0.03f
    }
}
