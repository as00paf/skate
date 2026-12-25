package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.systems.InputSystem
import com.pafoid.skate.engine.ecs.systems.System
import com.pafoid.skate.engine.ecs.systems.TerrainStreamingSystem
import com.pafoid.skate.engine.input.InputScheme
import com.pafoid.skate.engine.input.ProviderRawInput
import com.pafoid.skate.engine.render.cloth.ClothSheetSystem
import com.pafoid.skate.engine.render.terrain.TerrainStatsOverlaySystem
import com.pafoid.skate.engine.render.text.WorldTextSystem
import com.pafoid.skate.engine.render.ui.SdfFont
import com.pafoid.skate.engine.render.ui.SdfFontData
import com.pafoid.skate.engine.render.ui.UiFonts
import com.pafoid.skate.engine.ui.ActionPlaceholders
import com.pafoid.skate.engine.ui.ReaderUiInputSource
import com.pafoid.skate.engine.ui.UI_KEY_BACKSPACE
import com.pafoid.skate.engine.ui.UiRenderSystem
import com.pafoid.skate.engine.ui.readFontImportSettings
import java.io.File

/**
 * Typed text and Backspace reach game text inputs unless an editor overlay (ImGui) owns the keyboard or a rebind
 * takes the press.
 */
internal fun uiInputSource(inputSystem: InputSystem): ReaderUiInputSource {
    val provider = inputSystem.inputProvider
    val devices = ProviderRawInput(provider)
    val typingElsewhere = { provider.keyListener.captureKeyboard() || inputSystem.bindingListener.isBlocking }
    return ReaderUiInputSource(
        inputSystem.reader,
        typed = { provider.consumeTypedText().takeUnless { typingElsewhere() }.orEmpty() },
        erase = {
            !typingElsewhere() &&
                (devices.wasKeyPressed(UI_KEY_BACKSPACE) || provider.isKeyRepeated(UI_KEY_BACKSPACE))
        },
        gamepad = { inputSystem.schemes.active == InputScheme.GAMEPAD },
    )
}

/** The UI and overlay drawing, which a headless engine has none of. */
internal fun uiRenderSystems(
    engine: Engine,
    inputSystem: InputSystem,
    draws: (GameObject) -> Boolean,
): List<System> {
    val gameStrings = engine.gameStrings
    val geometry = engine.renderer.renderResources.renderPasses.geometry
    val fonts = UiFonts({ loadFont(engine.assetsManager, it) }, warn = { engine.logger.log(it, LogLevel.WARN) })
    return listOf(
        UiRenderSystem(
            drawList = { geometry.renderer2D.ui },
            strings = gameStrings,
            font = { fonts.default },
            fontFor = fonts::fontFor,
            textures = { engine.assetsManager.getTexture(it) },
            actions = ActionPlaceholders(
                actions = { inputSystem.actionMap },
                scheme = { engine.inputSchemes.active },
                lookup = { if (gameStrings.hasString(it)) gameStrings.getString(it) else null },
                locale = { gameStrings.locale },
            ),
        ).also { it.draws = draws },
        ClothSheetSystem(),
        WorldTextSystem({ geometry.renderer2D.worldText }, gameStrings, fonts),
        TerrainStatsOverlaySystem(
            drawList = { geometry.renderer2D.ui },
            font = { fonts.default },
            terrainLines = { engine.systemManager.getSystem<TerrainStreamingSystem>()?.statsLines().orEmpty() },
        ),
    )
}

private fun loadFont(assetsManager: AssetsManager, path: String?): SdfFontData {
    if (path == null) return SdfFont.load(null, paths = assetsManager.paths)
    val file = File(assetsManager.paths.localPath(path))
    require(file.isFile) { "file not found" }
    return SdfFont.load(file, readFontImportSettings(file))
}
