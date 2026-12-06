package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.commands.project.PhysicsRates
import java.io.File
import kotlin.math.abs

/** Choice lists of Project Settings (EDT-57), kept free of ImGui for tests. */
internal object ProjectSettingsChoices {
    /** Game languages: locale code and the label key. */
    val LANGUAGES = listOf("en" to "settings.editor.language.english", "fr" to "settings.editor.language.french")

    fun languageIndex(locale: String): Int = LANGUAGES.indexOfFirst { it.first == locale }.coerceAtLeast(0)

    /** The offered rate closest to [stepsPerSecond] (a hand-edited project can hold any number). */
    fun rateIndex(stepsPerSecond: Int): Int =
        PhysicsRates.CHOICES.indices.minBy { abs(PhysicsRates.CHOICES[it] - stepsPerSecond) }

    /** Where [defaultScene] is in [scenes], comparing normalized paths; -1 when it is not one of them. */
    fun sceneIndex(scenes: List<String>, defaultScene: String): Int {
        val target = File(defaultScene).normalize().path.replace('\\', '/')
        return scenes.indexOfFirst { File(it).normalize().path.replace('\\', '/') == target }
    }
}
