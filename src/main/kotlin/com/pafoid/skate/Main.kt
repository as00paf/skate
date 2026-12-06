package com.pafoid.skate

import com.pafoid.skate.editor.EditorScreen
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.game.player.SkateGameplay

fun main(args:Array<String>){
    SkateGameplay.register()
    val engine = Engine()
    val icon = Engine::class.java.getResourceAsStream(Assets.Classpath.APP_ICON)?.readAllBytes()
    val window = Window(title = "Skate Editor", icon = icon)

    engine.start(window.glfwWindow, window.device)
    SkateGameplay.install(engine)

    val editorScreen = EditorScreen(window, engine)
    editorScreen.init()
    engine.screens.add(editorScreen)

    window.show { dt ->
        engine.update(dt)
    }

    engine.destroy()
}