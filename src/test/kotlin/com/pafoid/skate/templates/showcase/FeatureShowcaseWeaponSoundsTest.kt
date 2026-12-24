package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.data.SoundBuffer
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.audio.AudioEngine
import com.pafoid.skate.engine.audio.FakeAudioBackend
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CameraComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.AudioSystem
import com.pafoid.skate.engine.ecs.systems.CameraManager
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.ProjectileSystem
import com.pafoid.skate.engine.ecs.systems.TransformSystem
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.physics3d.IPhysics3D
import com.pafoid.skate.engine.physics3d.PhysicsBackend
import com.pafoid.skate.engine.physics3d.PhysicsBackends
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.templates.WeaponSamples
import com.pafoid.skate.templates.blankAssets
import io.mockk.every
import io.mockk.mockk
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.math.asin
import kotlin.math.atan2

class FeatureShowcaseWeaponSoundsTest {
    private val engine = blankAssets().let { assets ->
        mockk<Engine>(relaxed = true).also { every { it.assetsManager } returns assets }
    }
    private val prefabs = PrefabsGenerator(engine).apply { projectAssetsDir = "P\\Assets\\" }
    private val scene = FeatureShowcase.populate(Scene(FeatureShowcase.SCENE_NAME), prefabs)
    private val physics: IPhysics3D = PhysicsBackends.create(PhysicsBackend.BULLET)
    private val logger = mockk<LoggerService>(relaxed = true)
    private val events = EventSystem(logger)
    private val library = WeaponLibrary().apply { define(WeaponSamples.weaponSet()) }
    private val player = named(FeatureShowcase.WEAPONS_PLAYER)
    private val holder = player.requireComponent<WeaponHolderComponent>()
    private val clips = mutableListOf<String>()
    private val al = FakeAudioBackend()
    private val weapons: WeaponSystem
    private val projectiles: ProjectileSystem
    private val audio: AudioSystem

    init {
        physics.setGravity(Vector3f())
        TransformSystem().also { it.init(scene) }.update(0f)
        TARGETS.forEach { physics.add(named(it)) }
        physics.step(DT)
        val queries = ScenePhysicsQueries.of(physics)
        val combat = CombatSystem(events) { queries }.also { it.init(scene) }
        weapons = WeaponSystem(events, { queries }, library, combat).also { it.init(scene) }
        projectiles = ProjectileSystem(events) { queries }.also { it.init(scene) }
        val assets = mockk<AssetsManager>(relaxed = true)
        every { assets.getSound(any()) } answers {
            val path = firstArg<String>()
            if (path !in clips) clips += path
            SoundBuffer(path).apply { bufferId = FIRST_BUFFER + clips.indexOf(path) }
        }
        val cameras = mockk<CameraManager>(relaxed = true)
        val eyes = named(FeatureShowcase.WEAPONS_CAMERA)
        every { cameras.camera } returns eyes.requireComponent<CameraComponent>()
        every { cameras.transform } returns eyes.requireComponent<Transform>()
        val defaults = EngineDefaultResolver()
        audio = AudioSystem(
            AudioEngine(logger, al.backend), logger, assets, cameras, eventSystem = events,
            localPath = { defaults.resolve(it)?.path ?: it },
        ).also {
            it.weapons = library
            it.init(scene)
        }
        scene.isRunning = true
    }

    @AfterEach
    fun tearDown() = physics.destroy()

    private fun named(name: String): GameObject = checkNotNull(scene.findFirstByName(name)) { "no $name" }

    private fun aimAt(target: String, above: Float = 0f) {
        val eye = player.worldPosition.add(0f, holder.eyeHeight, 0f)
        val to = named(target).worldPosition.add(0f, above, 0f).sub(eye).normalize()
        val controller = player.requireComponent<PlayerController>()
        controller.aimYaw = atan2(to.x, to.z)
        controller.aimPitch = Math.toDegrees(-asin(to.y).toDouble()).toFloat()
    }

    private fun heardOver(seconds: Float): Set<String> {
        val heard = mutableSetOf<String>()
        repeat((seconds / DT).toInt()) {
            weapons.update(DT)
            projectiles.update(DT)
            audio.update(DT)
            heard += al.playing.mapNotNull { clips.getOrNull(it.buffer - FIRST_BUFFER) }.map(::File)
                .filter { it.parentFile.name == "Weapons" }.map { it.nameWithoutExtension.substringBeforeLast('_') }
        }
        return heard
    }

    private fun bring(weapon: String) {
        if (weapon !in holder.weapons) holder.weapons += weapon
        holder.requestSwitch(holder.weapons.indexOf(weapon))
        heardOver(1f)
        al.sources.values.forEach { it.stopNow() }
        heardOver(DT)
    }

    private fun FakeAudioBackend.Source.stopNow() = al.sourceApi.stop(id)

    @Test
    fun `the pistol is heard with the wood of the crate, then reloads`() {
        aimAt(FeatureShowcase.WEAPONS_CRATE_NAMES[0])
        heardOver(1f)
        holder.requestFire()
        assertEquals(setOf("shot", "impact_wood"), heardOver(0.2f))
        assertEquals(named(FeatureShowcase.WEAPONS_CAMERA).worldPosition, al.listenerPosition)
        holder.requestReload()
        assertTrue(heardOver(2f).containsAll(listOf("reload", "reload_end")))
    }

    @Test
    fun `the shotgun and the launcher have their own shots, and the shell explodes`() {
        aimAt(FeatureShowcase.WEAPONS_CRATE_NAMES[0])
        holder.magazines[WeaponSamples.SHOTGUN] = 6
        bring(WeaponSamples.SHOTGUN)
        holder.requestFire()
        assertTrue(heardOver(0.2f).containsAll(listOf("shotgun", "impact_wood")))
        bring(WeaponSamples.LAUNCHER)
        aimAt(FeatureShowcase.WEAPONS_CRATE_NAMES[0], above = GRENADE_DROP)
        holder.requestFire()
        assertEquals(setOf("launcher", "explosion"), heardOver(2f))
    }

    private companion object {
        const val DT = 1f / 60f
        const val FIRST_BUFFER = 100
        const val GRENADE_DROP = 0.55f
        val TARGETS = FeatureShowcase.WEAPONS_CRATE_NAMES + FeatureShowcase.WEAPONS_DUMMY_NAMES +
            FeatureShowcase.WEAPONS_BACKSTOP
    }
}
