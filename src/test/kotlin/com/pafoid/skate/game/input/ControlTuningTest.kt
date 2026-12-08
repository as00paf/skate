package com.pafoid.skate.game.input

import com.pafoid.skate.editor.project.EngineAssetCopier
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import com.pafoid.skate.engine.gameplay.ConfigProperties
import com.pafoid.skate.game.player.SkateControllerConfig
import com.pafoid.skate.game.player.SkateGameplay
import com.pafoid.skate.game.player.SkateTrickInputComponent
import com.pafoid.skate.game.prefabs.Skater
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** GPL-35: trick and flick thresholds per control scheme, saved in the project's skater config. */
class ControlTuningTest {

    private val project: File = createTempDirectory("gpl35").toFile()
    private val paths = AssetPaths().also { it.projectRoot = project }

    init {
        SkateGameplay.register()
        CharacterConfigs.reader = { paths.readText(it) }
    }

    @AfterEach
    fun cleanup() {
        CharacterConfigs.reader = null
        project.deleteRecursively()
    }

    /** Edits one leaf of the project's copy of the skater config, as the Properties window's Apply does. */
    private fun editProjectCopy(path: String, value: JsonPrimitive) {
        val logical = EngineDefaults.logicalPath(Skater.CONFIG_PATH)!!
        if (paths.engineDefaults.overrideFile(logical) == null) {
            EngineAssetCopier().copyEngineDefaults(project, copyAll = false).getOrThrow()
            paths.engineDefaults.invalidate()
        }
        val copy = paths.engineDefaults.overrideFile(logical)!!
        copy.writeText(ConfigProperties.set(Json.parseToJsonElement(copy.readText()).jsonObject, path, value).toString())
        paths.engineDefaults.invalidate()
    }

    @Test
    fun `the engine skater config holds every scheme's shipped thresholds`() {
        val file = File("assets/Data/skater.character.json").readText()
        assertEquals(ControlTuning.defaults(), ControlTuning.decode("engine", file))
        assertEquals(ControlTuning.defaults(), SkateControllerConfig().controls)
    }

    @Test
    fun `a project edit tunes that scheme when the game starts`() {
        editProjectCopy("controls.ea_skate.flick.windowSec", JsonPrimitive(0.3))
        editProjectCopy("controls.session.popThreshold", JsonPrimitive(0.65))

        val ea = SkateTrickInputComponent(schemeId = "ea_skate")
        assertEquals(0.3f, ea.scheme.tricks.flick.windowSec)
        assertEquals(ControlSchemes.EA_SKATE.tricks.preload, ea.scheme.tricks.preload, "untouched values keep the shipped ones")
        assertEquals(ControlSchemes.EA_SKATE.bindings, ea.scheme.bindings)
        assertEquals(0.65f, SkateTrickInputComponent(schemeId = "session").scheme.tricks.popThreshold)
        assertEquals(ControlSchemes.THPS.tricks, SkateTrickInputComponent(schemeId = "thps").scheme.tricks)
    }

    @Test
    fun `the tuning is read once per run and again after a reset`() {
        val input = SkateTrickInputComponent(schemeId = "ea_skate")
        assertEquals(0.45f, input.scheme.tricks.flick.windowSec)

        editProjectCopy("controls.ea_skate.flick.windowSec", JsonPrimitive(0.35))
        assertEquals(0.45f, input.scheme.tricks.flick.windowSec, "a running game keeps what it started with")
        input.reset()
        assertEquals(0.35f, input.scheme.tricks.flick.windowSec)
    }

    @Test
    fun `a config without a controls section, or an unreadable one, keeps the shipped thresholds`() {
        assertEquals(ControlTuning.defaults(), ControlTuning.decode("old", """{ "push": { "acceleration": 3 } }"""))
        assertEquals(ControlTuning.defaults(), ControlTuning.decode("bad", "not json"))
        assertEquals(ControlTuning.defaults(), ControlTuning.decode("none", null))
        val partial = ControlTuning.decode("partial", """{ "controls": { "thps": { "directionThreshold": 0.3 } } }""")
        val schemes = ControlTuning.schemes(partial)
        assertEquals(0.3f, schemes.getValue("thps").tricks.directionThreshold)
        assertSame(ControlSchemes.EA_SKATE, schemes.getValue("ea_skate"), "a scheme missing from the file is the shipped one")
    }

    @Test
    fun `out of range values are kept in range`() {
        val wild = TrickInputSettings(
            flick = FlickSettings(windowSec = -1f, endRadius = 0.1f, deadZone = 0.4f, sectors = 99, quarterCircleDeg = 200f, halfCircleDeg = 100f),
            preload = 2f, popThreshold = -1f, directionThreshold = 5f,
        )
        val tuned = ControlTuning.schemes(mapOf("ea_skate" to wild)).getValue("ea_skate").tricks
        assertEquals(1f, tuned.preload)
        assertEquals(0f, tuned.popThreshold)
        assertEquals(1f, tuned.directionThreshold)
        assertEquals(0.4f, tuned.flick.endRadius, "the end radius is never inside the dead zone")
        assertEquals(16, tuned.flick.sectors)
        assertEquals(200f, tuned.flick.halfCircleDeg, "a half circle is at least a quarter circle")
        assertEquals(0.01f, tuned.flick.windowSec)
    }

    @Test
    fun `the controls section round trips through the config file`() {
        val config = SkateControllerConfig(controls = mapOf("thps" to TrickInputSettings(directionThreshold = 0.7f)))
        val text = CharacterConfigs.json.encodeToString(config)
        assertEquals(config.controls, CharacterConfigs.json.decodeFromString<SkateControllerConfig>(text).controls)
        assertEquals(config.controls, ControlTuning.decode("x", text))
    }
}
