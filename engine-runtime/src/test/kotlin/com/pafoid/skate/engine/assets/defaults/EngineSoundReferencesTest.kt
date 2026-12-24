package com.pafoid.skate.engine.assets.defaults

import com.pafoid.skate.engine.audio.DestructionAudioConfig
import com.pafoid.skate.engine.audio.DestructionSoundKind
import com.pafoid.skate.engine.audio.DestructionSounds
import com.pafoid.skate.engine.audio.OverlaySurfaces
import com.pafoid.skate.engine.audio.SurfaceAudioConfig
import com.pafoid.skate.engine.audio.SurfaceSoundKind
import com.pafoid.skate.engine.audio.SwimAudioConfig
import com.pafoid.skate.engine.audio.VehicleEngineAudioConfig
import com.pafoid.skate.engine.audio.WaterAudioConfig
import com.pafoid.skate.engine.audio.WeaponSoundKind
import com.pafoid.skate.engine.audio.WeaponSounds
import com.pafoid.skate.engine.events.AttackRequest
import com.pafoid.skate.engine.gameplay.combat.AttackKind
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File

class EngineSoundReferencesTest {

    private val root = File(System.getProperty("user.dir"))
    private val assets = File(root, EngineDefaults.REPO_ASSETS_DIR)

    private val shipped: Set<String> = File(assets, "Sounds").walkTopDown().filter { it.isFile }
        .map { EngineDefaults.reference(it.relativeTo(assets).invariantSeparatorsPath) }.toSet()

    @Test
    fun CatalogSounds_AreInTheInstallsAssets() {
        assertEquals(emptyList<String>(), EngineDefaults.Sounds.ALL.filterNot { it in shipped })
    }

    @Test
    fun SoundsTheAudioSystemPlaysByDefault_AreCatalogSounds() {
        val surfaces = SurfaceAudioConfig()
        val destruction = DestructionAudioConfig()
        val swim = SwimAudioConfig()
        val water = WaterAudioConfig()
        val engine = VehicleEngineAudioConfig()
        val surfaceClips = (SurfaceTypes.ALL + OverlaySurfaces.ALL)
            .flatMap { s -> SurfaceSoundKind.entries.flatMap { surfaces.clips(s, it) } }
        val destructionClips = DestructionSounds.BUILT_IN
            .flatMap { s -> DestructionSoundKind.entries.flatMap { destruction.clips(s, it) } }
        val weaponClips = (SurfaceTypes.ALL.map { it.id } + "").flatMap { surface ->
            WeaponSoundKind.entries.flatMap { WeaponSounds.clips(null, it, surface) }
        }
        val attackClips = AttackKind.entries.flatMap { kind ->
            val attack = AttackRequest(null, kind, Vector3f(), Vector3f(), 1f)
            WeaponSoundKind.entries.flatMap { WeaponSounds.clips(attack, it) }
        }
        val played = attackClips + weaponClips + surfaceClips + destructionClips +
            swim.strokeClips + swim.gaspClips + swim.underwaterAmbienceClip + swim.heartbeatClip +
            water.ambienceClip + water.splashClips + engine.loadLow.clip + engine.loadHigh.clip + engine.coast.clip +
            engine.limiter.clip + engine.shiftClip
        assertEquals(emptySet<String>(), played.toSet() - EngineDefaults.Sounds.ALL.toSet())
    }

    @Test
    fun SoundsNamedInCodeTemplatesAndData_AreInTheInstallsAssets() {
        val named = SCANNED_DIRS.map { File(root, it) }.flatMap { dir ->
            dir.walkTopDown().onEnter { it.name !in SKIPPED_DIRS }
                .filter { it.isFile && it.extension.lowercase() in TEXT_EXTENSIONS }
                .flatMap { file ->
                    val from = file.relativeTo(root).invariantSeparatorsPath
                    SOUND.findAll(file.readText()).map { it.value to from }
                }
        }
        assertTrue(named.any { it.first == EngineDefaults.Sounds.MUSIC }, "the scan finds the names it looks for")
        assertEquals(emptyList<Pair<String, String>>(), named.filterNot { it.first in shipped })
    }

    private companion object {
        val SOUND = Regex("""engine:Sounds/[^"'`$*<>\r\n]*?\.(?:wav|ogg|mp3)""")
        val SCANNED_DIRS =
            listOf("src/main", "engine-runtime/src/main", "engine-desktop/src/main", "android", "tools", "assets")
        val SKIPPED_DIRS = setOf("build", "test", "Sounds", ".gradle")
        val TEXT_EXTENSIONS = setOf(
            "kt", "kts", "java", "lua", "ts", "js", "py", "md", "json", "jsonl", "scene", "prefab", "skmat",
            "skfracture", "skfoliage", "sksurface", "skateproject",
        )
    }
}
