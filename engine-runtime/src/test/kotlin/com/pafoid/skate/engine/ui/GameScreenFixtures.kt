package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.Scene

/** A playing level holding the stock [kinds] screens, as a game puts them in its scene. */
fun playingLevel(vararg kinds: UiKind = arrayOf(UiKind.PAUSE_MENU)): Scene = Scene("Level").apply {
    isRunning = true
    kinds.forEach { addChild(UiFactory.create(it)) }
}
