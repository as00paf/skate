package com.pafoid.skate.editor.settings

import com.pafoid.skate.editor.commands.project.SetProjectShadowQualityCommand
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.engine.settings.ShadowQuality
import com.pafoid.skate.engine.settings.toLevel
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ShadowQualitySettingTest {

    @TempDir
    lateinit var dir: File

    private val initial = ShadowSettings.quality

    @AfterEach
    fun restore() {
        ShadowSettings.quality = initial
    }

    @Test
    fun applyToEngineSetsTheShadowTier() {
        GraphicsSettings(shadowQuality = ShadowQuality.HIGH).applyToEngine()
        assertEquals(ShadowQualityLevel.HIGH, ShadowSettings.quality)
        GraphicsSettings(shadowQuality = ShadowQuality.LOW).applyToEngine()
        assertEquals(ShadowQualityLevel.LOW, ShadowSettings.quality)
    }

    @Test
    fun projectShadowQualityCommandAppliesAtOnceAndUndoRestores() {
        val project = Project(name = "p", projectPath = "p.skateproject", defaultScene = "s", scenesPath = emptyList())
        val command = SetProjectShadowQualityCommand(project, ShadowQuality.LOW)
        command.execute()
        assertEquals(ShadowQualityLevel.LOW, ShadowSettings.quality)
        command.undo()
        assertEquals(ShadowQuality.MEDIUM.toLevel(), ShadowSettings.quality)
    }
}
