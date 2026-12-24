package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.CombatAnimation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.assets.data.models.animations.SkeletonPose
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.CharacterAnimationComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.HeldWeaponComponent
import com.pafoid.skate.engine.ecs.components.SkeletonComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.components.WeaponPoseComponent
import com.pafoid.skate.engine.gameplay.weapons.WeaponClass
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponState
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeaponPoseSystemTest {
    private val scene = Scene("hold")
    private var state: WeaponState? = null
    private val poses = WeaponPoseSystem(EventSystem()) { state }
    private val places = WeaponPlacementSystem { null }

    private fun gun(id: String) = GameObject("gun $id").addComponent(Transform()).addComponent(HeldWeaponComponent(id))

    private fun character(vararg guns: String) = GameObject("Soldier").addComponent(Transform())
        .addComponent(Animator())
        .addComponent(SkeletonComponent(SkeletonPose(Skeleton(Bone(0, "root"), 1))))
        .addComponent(WeaponPoseComponent())
        .also { go ->
            guns.forEach { go.addChild(gun(it)) }
            scene.addChild(go)
            listOf(poses, places).forEach { it.init(scene) }
            scene.isRunning = true
        }

    private fun run(frames: Int = 40) = repeat(frames) {
        poses.update(1 / 60f)
        places.update(1 / 60f)
    }

    private fun GameObject.shown() =
        children.filter { it.isVisible }.map { it.requireComponent<HeldWeaponComponent>().weaponId }

    private fun weapon(id: String, sort: WeaponClass) = WeaponState(WeaponDefinition(id, weaponClass = sort))

    @Test
    fun OnlyTheWeaponInHand_Shows_AndSwitchingChangesTheHold() {
        val go = character("pistol", "rifle").addComponent(WeaponHolderComponent(mutableListOf("pistol", "rifle")))
        val pose = go.requireComponent<WeaponPoseComponent>()
        state = weapon("pistol", WeaponClass.PISTOL)
        run()
        assertEquals(listOf("pistol"), go.shown())
        assertSame(pose.hold, go.requireComponent<Animator>().weaponHold)
        val blade = pose.hold.blade
        state = weapon("rifle", WeaponClass.RIFLE)
        run()
        assertEquals(listOf("rifle"), go.shown())
        assertTrue(pose.hold.blade > blade)
    }

    @Test
    fun NoWeapon_ShowsNoModel_AndLeavesTheAnimationToTheUnarmedSet() {
        val go = character("pistol").addComponent(WeaponHolderComponent())
        run()
        assertEquals(emptyList<String>(), go.shown())
        assertEquals(0f, go.requireComponent<WeaponPoseComponent>().hold.weight)
    }

    @Test
    fun CharacterWithoutAHolder_KeepsItsOwnWeapon_AndRaisesItToAim() {
        val go = character("").addComponent(CharacterAnimationComponent())
        val hold = go.requireComponent<WeaponPoseComponent>().hold
        run()
        assertEquals(listOf(""), go.shown())
        val low = hold.position.y
        go.requireComponent<CharacterAnimationComponent>().bools[CombatAnimation.AIM] = true
        run()
        assertTrue(hold.position.y > low + 0.2f, "$low to ${hold.position.y}")
    }

    @Test
    fun Death_DropsTheHold_AndTheGunStaysWithTheHand() {
        val go = character("").addComponent(HealthComponent(max = 10f))
        run()
        go.requireComponent<HealthComponent>().run { current = 0f; dead = true }
        run(2)
        assertEquals(0f, go.requireComponent<WeaponPoseComponent>().hold.weight)
        assertEquals(listOf(""), go.shown())
    }

    @Test
    fun Disabled_GivesTheArmsBack() {
        val go = character("")
        run()
        go.requireComponent<WeaponPoseComponent>().enabled = false
        run(1)
        assertNull(go.requireComponent<Animator>().weaponHold)
    }

    @Test
    fun FirstPersonArms_HideWithoutTheirCamera() {
        val go = character("")
        go.requireComponent<WeaponPoseComponent>().firstPerson = true
        run()
        assertFalse(go.isVisible)
    }
}
