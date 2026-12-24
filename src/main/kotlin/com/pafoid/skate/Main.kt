package com.pafoid.skate

import com.pafoid.skate.editor.EditorLaunch
import com.pafoid.skate.editor.EditorScreen
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.Window
import com.pafoid.skate.engine.platform.LwjglNatives

fun main(args:Array<String>){
    LwjglNatives.prepare()
    val engine = Engine()
    val icon = Engine::class.java.getResourceAsStream(Assets.Classpath.APP_ICON)?.readAllBytes()
    val window = Window(title = "Skate Editor", icon = icon)

    engine.start(window.glfwWindow, window.device)

    val editorScreen = EditorScreen(window, engine)
    editorScreen.init(EditorLaunch.parse(args, System.getenv()))
    engine.screens.add(editorScreen)

    window.show { dt ->
        engine.update(dt)
    }

    engine.destroy()
}