package com.pafoid.skate.engine.ecs.components

/** The group a component is listed under in Add Component and in the AI kit's component references. */
enum class ComponentCategory(val id: String) {
    GENERAL("general"),
    RENDERING("rendering"),
    LIGHTING("lighting"),
    CAMERA("camera"),
    PHYSICS("physics"),
    ANIMATION("animation"),
    AUDIO("audio"),
    INPUT("input"),
    GAMEPLAY("gameplay"),
    UI("ui"),
    SCRIPTING("scripting"),
    NETWORK("network"),
    SCENE("scene"),
    GAME("game");

    val nameKey: String get() = "lbl.component_category.$id"
}
