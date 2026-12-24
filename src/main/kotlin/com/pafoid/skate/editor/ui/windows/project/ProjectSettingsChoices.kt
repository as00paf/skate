package com.pafoid.skate.editor.ui.windows.project

import com.pafoid.skate.editor.commands.project.PhysicsRates
import java.io.File
import kotlin.math.abs

internal object ProjectSettingsChoices {
    val LANGUAGES = listOf("en" to "settings.editor.language.english", "fr" to "settings.editor.language.french")

    fun languageIndex(locale: String): Int = LANGUAGES.indexOfFirst { it.first == locale }.coerceAtLeast(0)

    fun rateIndex(stepsPerSecond: Int): Int =
        PhysicsRates.CHOICES.indices.minBy { abs(PhysicsRates.CHOICES[it] - stepsPerSecond) }

    fun sceneIndex(scenes: List<String>, defaultScene: String): Int {
        val target = File(defaultScene).normalize().path.replace('\\', '/')
        return scenes.indexOfFirst { File(it).normalize().path.replace('\\', '/') == target }
    }
}
