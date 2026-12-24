package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ActionValue
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.FirstPersonCameraComponent
import com.pafoid.skate.engine.ecs.components.HealthComponent
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.events.Exploded
import com.pafoid.skate.engine.gameplay.camera.FirstPersonEffects
import com.pafoid.skate.engine.gameplay.camera.LookSettings
import com.pafoid.skate.engine.gameplay.weapons.AimDefinition
import com.pafoid.skate.engine.gameplay.weapons.FireMode
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.gameplay.weapons.Weapons
import com.pafoid.skate.engine.requireComponent
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.tan

/** The weapon and the first-person camera together, as a frame runs them. */
class FirstPersonWeaponTest {
    private val dt = 1f / 60f
    private val events = EventSystem()
    private val scene = Scene("ads")
    private val library = WeaponLibrary().also {
        it.define(
            WeaponSet(
                listOf(
                    WeaponDefinition(
                        "rifle", fireMode = FireMode.AUTO, magazineSize = 60, drawSeconds = 0f, recoil = 2f,
                        aim = AimDefinition(zoom = 2f, seconds = 0.2f),
                    ),
                ),
            ),
        )
    }
    private var settings = LookSettings.DEFAULT
    private val holder = WeaponHolderComponent(mutableListOf("rifle"))
    private val player = GameObject("Player").addComponent(Transform(Vector3f()))
        .addComponent(PlayerController()).addComponent(LocomotionComponent()).addComponent(InputStateComponent())
        .addComponent(HealthComponent(max = 100f)).addComponent(holder)
    private val lens = CameraComponent(fov = 60f)
    private val camera = FirstPersonCameraComponent(targetName = "Player", pitch = 0f)
    private val eyes = GameObject("Eyes").addComponent(lens).addComponent(Transform()).addComponent(camera)
    private val weapons = WeaponSystem(events, { null }, library, CombatSystem(events) { null })
    private val cameras = CameraCycleSystem(null, { lens }, events, { settings }) { _, _ -> }

    private val view get() = eyes.requireComponent<Transform>()
    private val input get() = player.requireComponent<InputStateComponent>()

    init {
        scene.addChild(player)
        scene.addChild(eyes)
        weapons.init(scene)
        cameras.init(scene)
        scene.isRunning = true
        frames(1)
    }

    private fun frames(n: Int, aim: Boolean = false) = repeat(n) {
        input.sampled.getOrPut(Weapons.AIM, ::ActionValue).set(aim, pressed = false, released = false, value = 0f)
        weapons.update(dt)
        cameras.update(dt)
    }

    private fun magnification() = tan(Math.toRadians(30.0)) / tan(Math.toRadians(lens.fov / 2.0))

    @Test
    fun Aim_FovReachesTheWeaponsZoomInItsTime_AndReturns() {
        frames(6, aim = true)
        assertEquals(1.5, magnification(), 1e-3, "half way")
        frames(7, aim = true)
        assertEquals(2.0, magnification(), 1e-3)
        frames(60, aim = true)
        assertEquals(2.0, magnification(), 1e-3, "held")
        frames(13)
        assertEquals(60f, lens.fov)
        lens.fov = 80f
        frames(1)
        assertEquals(80f, lens.fov, "left alone at the hip")
    }

    @Test
    fun Aim_EndsWithAReload_ADeath_AndTheRun() {
        holder.requestFire()
        frames(13, aim = true)
        assertTrue(lens.fov < 40f)
        holder.requestReload()
        frames(13, aim = true)
        assertEquals(60f, lens.fov, "both hands are busy")
        frames(120, aim = true)
        assertTrue(lens.fov < 40f, "up again once reloaded")
        player.requireComponent<HealthComponent>().dead = true
        frames(1, aim = true)
        assertEquals(60f, lens.fov)

        player.requireComponent<HealthComponent>().dead = false
        frames(13, aim = true)
        assertTrue(lens.fov < 40f)
        scene.isRunning = false
        cameras.update(dt)
        assertEquals(60f, lens.fov, "the scene keeps its own field of view")
    }

    @Test
    fun Recoil_PushesTheViewAndTheAimUp_AndComesBack() {
        holder.requestFire()
        frames(1)
        assertEquals(-2f, view.rotation.x, 1e-3f, "negative looks up")
        assertEquals(-2f, player.requireComponent<PlayerController>().aimPitch, 1e-3f)
        frames(60)
        assertEquals(0f, view.rotation.x, 0.01f)
    }

    @Test
    fun Recoil_StopsAtTheLookLimit() {
        camera.state.lookPitch = camera.minPitch + 1f
        repeat(20) {
            holder.requestFire(hold = true)
            frames(1)
            assertTrue(view.rotation.x >= camera.minPitch, "pitch ${view.rotation.x}")
        }
    }

    @Test
    fun Explosion_ShakesTheView_NotTheAim_AndFadesToZero() {
        val still = Vector3f(view.translation)
        events.publish(Exploded(null, null, Vector3f(3f, 0f, 0f), Vector3f(0f, 1f, 0f), "", 4f))
        var moved = 0f
        repeat(20) {
            frames(1)
            moved = maxOf(moved, view.translation.distance(still))
            assertEquals(0f, player.requireComponent<PlayerController>().aimPitch)
        }
        assertTrue(moved in 0.01f..0.2f, "moved $moved m")
        frames(60)
        assertEquals(0f, camera.state.trauma)
        assertEquals(0f, view.translation.distance(still), 1e-5f)
        assertEquals(0f, view.rotation.z, 1e-5f)
    }

    @Test
    fun Explosion_ShakesLessFartherAway() {
        fun trauma(distance: Float) = FirstPersonEffects.blastShake(camera, distance, radius = 4f)
        assertEquals(camera.explosionShake, trauma(3f))
        assertEquals(camera.explosionShake / 2f, trauma(4f + camera.explosionShakeRange / 2f), 1e-5f)
        assertEquals(0f, trauma(4f + camera.explosionShakeRange))
    }

    @Test
    fun LookSettings_ScaleTheLook_AndAimingSlowsIt() {
        fun turned(aim: Boolean = false): Float {
            input.cameraLook.set(0f, 4f)
            input.mouseLook.set(0f, 4f)
            val before = camera.state.lookPitch
            frames(1, aim)
            input.cameraLook.set(0f, 0f)
            input.mouseLook.set(0f, 0f)
            return camera.state.lookPitch - before
        }
        assertEquals(4f, turned(), 1e-3f)
        settings = LookSettings(mouse = 0.5f, stick = 3f)
        assertEquals(2f, turned(), 1e-3f)
        settings = LookSettings(invertMouse = true)
        assertEquals(-4f, turned(), 1e-3f)
        settings = LookSettings.DEFAULT
        frames(13, aim = true)
        assertEquals(2f, turned(aim = true), 1e-3f, "half, at a zoom of 2")
        settings = LookSettings(aimed = 1.5f)
        assertEquals(3f, turned(aim = true), 1e-3f)
    }
}
