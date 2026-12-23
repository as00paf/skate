package com.pafoid.skate.engine.ui.replay

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.defaults.EngineRoot
import com.pafoid.skate.engine.assets.strings.StringTables
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.gameplay.replay.ReplayCameraMode
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UITextComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class ReplayScreenStringsTest {
    private val tables = File(EngineRoot.dir, Assets.Strings.GAME_STRINGS)

    private fun keysOf(go: GameObject): List<String> =
        listOfNotNull(go.getComponent<UITextComponent>()?.key, go.getComponent<UIButtonComponent>()?.labelKey) +
            go.children.flatMap(::keysOf)

    private val cameras = ReplayCameraMode.entries.map { "replay.camera.${it.name.lowercase()}" }
    private val hints = listOf(
        "replay.hint.orbit.keyboard", "replay.hint.orbit.gamepad",
        "replay.hint.free.keyboard", "replay.hint.free.gamepad",
    )
    private val stages = ReplayVideoStage.entries.map { "replay.progress.${it.name.lowercase()}" }
    private val failures = listOf("no_space", "disk_full", "other")
        .flatMap { listOf("replay.failed.$it", "replay.failed.$it.detail") }
    private val controls = listOf(
        "replay.time", "replay.time.limited", "replay.clip", "replay.play", "replay.pause", "replay.speed",
        "replay.hud.on", "replay.hud.off",
        "replay.export", "replay.export.unavailable", "replay.export.summary", "replay.hint.camera",
        "replay.saved.title", "replay.saved.name", "replay.saved.folder", "replay.failed.title", "pause.replay",
    )
    private val shown = keysOf(ReplayScreen.create()).filter { it.isNotEmpty() } +
        cameras + hints + stages + failures + controls

    @Test
    fun EveryText_IsInTheEngineTables_InEveryLanguage() {
        val english = StringTables.merged(tables).stringPropertyNames()
        val french = tables.listFiles { f -> f.name.endsWith("_fr.properties") }.orEmpty()
            .flatMapTo(HashSet()) { StringTables.read(it).stringPropertyNames() }
        assertEquals(emptyList<String>(), shown.filterNot { it in english })
        assertEquals(emptyList<String>(), shown.filterNot { it in french })
    }

    @Test
    fun ControlLabels_FitTheirButtons_InEveryLanguage() {
        val row = listOf(
            "replay.play", "replay.pause", "replay.hud.on", "replay.hud.off", "replay.hide_controls",
            "replay.mark_start", "replay.mark_end", "replay.clear_marks", "replay.export",
            "replay.export.unavailable", "pause.back",
        )
        for (locale in listOf("en", "fr")) {
            val table = StringTables.merged(tables, locale)
            assertEquals(emptyList<String>(), row.filter { table.getProperty(it).length > BUTTON_CHARACTERS }, locale)
            val lines = hints + "replay.hint.camera"
            assertEquals(emptyList<String>(), lines.filter { table.getProperty(it).length > HINT_CHARACTERS }, locale)
        }
    }

    private companion object {
        const val BUTTON_CHARACTERS = 19
        const val HINT_CHARACTERS = 124
    }
}
