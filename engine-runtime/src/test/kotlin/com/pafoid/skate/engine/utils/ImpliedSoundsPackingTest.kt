package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.defaults.EngineDefaultResolver
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.audio.DestructionSounds
import com.pafoid.skate.engine.audio.VehicleEngineSounds
import com.pafoid.skate.engine.audio.WaterAudio
import com.pafoid.skate.engine.audio.WeaponSounds
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AttackComponent
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.VehicleComponent
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.project.Project
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ImpliedSoundsPackingTest {
    @TempDir
    lateinit var dir: File

    private val engineRoot = File(System.getProperty("user.dir"))

    private fun packedSounds(attach: GameObject.() -> Unit): Set<String> {
        val projectDir = File(dir, "Game").also { ProjectLayout.create(it) }
        val serializer = Serializer(AssetPaths().apply {
            projectRoot = projectDir.absoluteFile
            engineDefaults = EngineDefaultResolver(engineRoot) { projectRoot }
        })
        val body = GameObject("Body").addComponent(Transform())
        body.attach()
        val scene = Scene("Main").apply { addChild(body) }
        val sceneFile = File(ProjectLayout.scenesDir(projectDir), "Main.scene")
        sceneFile.writeText(serializer.encodeFile(FileKind.SCENE, scene))
        val file = File(projectDir, "Game.skateproject")
        val project = Project(
            name = "Game", projectPath = file.absolutePath, defaultScene = sceneFile.absolutePath,
            scenesPath = listOf(sceneFile.absolutePath),
        )
        file.writeText(Serializer().encodeFile(FileKind.PROJECT, project))
        val packer = AssetsPacker(LoggerService(), gameStringsDir = File(dir, "no-strings"), engineRoot = engineRoot)
        return packer.select(project).engineReferences.filter { it.startsWith("engine:Sounds/") }.toSet()
    }

    @Test
    fun Vehicle_PacksItsEngineAndItsTyreAndSkidLoops() {
        val sounds = packedSounds { addComponent(VehicleComponent()) }
        assertTrue("engine:Sounds/Surfaces/snow/skid_01.wav" in sounds)
        assertTrue("engine:Sounds/Surfaces/concrete/skid_01.wav" in sounds)
        assertTrue(sounds.containsAll(VehicleEngineSounds.ALL), "$sounds")
        val tyres = sounds - VehicleEngineSounds.ALL.toSet()
        assertEquals(16, tyres.size, "a tyre and a skid loop for each of 8 surfaces: $tyres")
        assertTrue(tyres.all { "/tyre_" in it || "/skid_" in it }, "$tyres")
    }

    @Test
    fun Character_PacksFootstepsLandingsAndSplashes() {
        val sounds = packedSounds { addComponent(GroundStateComponent()) }
        assertTrue("engine:Sounds/Surfaces/grass/footstep_03.wav" in sounds)
        assertTrue("engine:Sounds/Surfaces/puddle/land_02.wav" in sounds)
        assertTrue(sounds.containsAll(WaterAudio.DEFAULT_SPLASHES))
        assertTrue(sounds.none { "/tyre_" in it || "/roll_" in it })
    }

    @Test
    fun Skater_PacksTheBoardsLoopsAndLandings() {
        val sounds = packedSounds { addComponent(SkateStateComponent()) }
        val expected = listOf("wood/roll_01", "wood/slide_01", "wood/land_01", "metal/grind_01", "coping/grind_01")
        assertTrue(sounds.containsAll(expected.map { "engine:Sounds/Surfaces/$it.wav" }), "$sounds")
    }

    @Test
    fun Destructible_PacksTheDestructionAndExplosionSounds() {
        val expected = (DestructionSounds.ALL_PLACEHOLDERS + WeaponSounds.EXPLOSIONS).toSet()
        assertEquals(expected, packedSounds { addComponent(DestructibleComponent()) })
    }

    @Test
    fun WeaponHolder_PacksTheWeaponSounds() {
        assertEquals(WeaponSounds.WEAPONS.toSet(), packedSounds { addComponent(WeaponHolderComponent()) })
    }

    @Test
    fun Attack_PacksTheAttackSounds_AndTheClipsItNames() {
        val sounds = packedSounds {
            addComponent(AttackComponent(attackClip = "engine:Sounds/Weapons/launcher_01.wav", hitClip = "none"))
        }
        assertEquals(WeaponSounds.ATTACKS.toSet() + "engine:Sounds/Weapons/launcher_01.wav", sounds)
        assertTrue(sounds.none { "/explosion_" in it || "/reload_" in it })
    }

    @Test
    fun SceneWithNoneOfThem_PacksNoSounds() {
        assertEquals(emptySet<String>(), packedSounds {})
    }
}
