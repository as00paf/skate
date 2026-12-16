package com.pafoid.skate.engine.gameplay.skate.player
import com.pafoid.skate.editor.imgui.components.AssetRefs
import com.pafoid.skate.editor.ui.windows.assetBrowser.AssetBrowserListing
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.ecs.components.SkateTrickInputComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class SkateTrickInputControlsPickerTest {
    private val field = SkateTrickInputComponent::class.java.getDeclaredField("controlsPath")

    @Test
    fun ControlsPathPicker_ListsOnlyCharacterConfigs(@TempDir root: File) {
        File(root, "Assets/Data").mkdirs()
        File(root, "Assets/Data/rider.character.json").writeText("{}")
        File(root, "Assets/Data/tricks.json").writeText("{}")
        File(root, "Assets/Data/levels.csv").writeText("a")

        assertEquals(AssetFolder.DATA, AssetRefs.kindOf(field))
        val offered = AssetRefs.candidates(AssetBrowserListing(), root, AssetFolder.DATA, AssetRefs.nameFilterOf(field))

        assertTrue(offered.any { it.endsWith("rider.character.json") }, "the project's character config: $offered")
        assertTrue(offered.isNotEmpty() && offered.all { it.endsWith(".character.json", ignoreCase = true) }, "$offered")
    }

    @Test
    fun TheDefaultSkaterConfig_PassesTheFilter() {
        assertTrue(AssetRefs.nameFilterOf(field)(SkateTrickInputComponent().controlsPath))
    }
}
