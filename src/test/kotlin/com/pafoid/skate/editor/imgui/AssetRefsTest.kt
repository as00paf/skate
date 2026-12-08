package com.pafoid.skate.editor.imgui

import com.pafoid.skate.editor.imgui.components.AssetRefs
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.editor.ui.windows.assetBrowser.AssetBrowserListing
import com.pafoid.skate.engine.ecs.components.AssetRef
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AssetRefsTest {

    @Test
    fun AssetRefs_AnnotationGivesTheFieldKind() {
        val destructible = DestructibleComponent::class.java
        assertEquals(AssetFolder.MODELS, AssetRefs.kindOf(destructible.getDeclaredField("fracture")))
        assertNull(AssetRefs.kindOf(destructible.getDeclaredField("surface")))
    }

    @Test
    fun AssetRefs_AcceptsOnlyFilesOfTheKind() {
        assertTrue(AssetRefs.accepts(AssetFolder.MODELS, "Assets/Models/rock.glb"))
        assertTrue(AssetRefs.accepts(AssetFolder.MODELS, "engine:Models/cube.obj"))
        assertTrue(AssetRefs.accepts(AssetFolder.TEXTURES, "C:\\p\\Assets\\Textures\\a.PNG"))
        assertFalse(AssetRefs.accepts(AssetFolder.TEXTURES, "Assets/Models/rock.glb"))
        assertFalse(AssetRefs.accepts(AssetFolder.SOUNDS, ""))
    }

    @Test
    fun AssetRefs_DropValueRejectsOtherKinds() {
        assertEquals("a/b.wav", AssetRefs.dropValue(AssetFolder.SOUNDS, "a/b.wav"))
        assertNull(AssetRefs.dropValue(AssetFolder.SOUNDS, "a/b.png"))
        assertNull(AssetRefs.dropValue(AssetFolder.SOUNDS, null))
    }

    @Test
    fun AssetRefs_FlagsMissingFiles(@TempDir root: File) {
        val paths = AssetPaths().apply { projectRoot = root }
        File(root, "Assets/Models").mkdirs()
        File(root, "Assets/Models/rock.glb").writeText("x")
        assertTrue(AssetRefs.exists(paths, "Assets/Models/rock.glb"))
        assertTrue(AssetRefs.exists(paths, File(root, "Assets/Models/rock.glb").path))
        assertFalse(AssetRefs.exists(paths, "Assets/Models/gone.glb"))
        assertFalse(AssetRefs.exists(paths, "engine:Models/does_not_exist.obj"))
        assertTrue(AssetRefs.exists(paths, ""), "an empty reference is not a missing file")
    }

    @Test
    fun AssetRefs_FilterMatchesAnywhereIgnoringCase() {
        val all = listOf("Assets/Models/Rock.glb", "engine:Models/cube.obj")
        assertEquals(all, AssetRefs.filter(all, " "))
        assertEquals(listOf("Assets/Models/Rock.glb"), AssetRefs.filter(all, "rock"))
    }

    /** Fields as a component declares them: a character config, and any data file. */
    @Suppress("unused")
    private class Configs {
        @AssetRef(AssetFolder.DATA, endsWith = ".character.json") var controlsPath: String = ""
        @AssetRef(AssetFolder.DATA) var anyData: String = ""
    }

    @Test
    fun AssetRefs_AnnotationCarriesTheFileNameFilter() {
        val controls = Configs::class.java.getDeclaredField("controlsPath")
        assertEquals(".character.json", controls.getAnnotation(AssetRef::class.java).endsWith)
        val accept = AssetRefs.nameFilterOf(controls)
        assertTrue(accept("Assets/Data/skater.character.json"))
        assertTrue(accept("engine:Data/Skater.CHARACTER.JSON"))
        assertFalse(accept("Assets/Data/tricks.json"))
        assertTrue(AssetRefs.nameFilterOf(Configs::class.java.getDeclaredField("anyData"))("Assets/Data/tricks.json"))
    }

    @Test
    fun AssetRefs_CandidatesHonourTheFileNameFilter(@TempDir root: File) {
        File(root, "Assets/Data").mkdirs()
        File(root, "Assets/Data/rider.character.json").writeText("{}")
        File(root, "Assets/Data/tricks.json").writeText("{}")
        val listing = AssetBrowserListing()

        val all = AssetRefs.candidates(listing, root, AssetFolder.DATA)
        val characters = AssetRefs.candidates(
            listing, root, AssetFolder.DATA, AssetRefs.nameFilterOf(Configs::class.java.getDeclaredField("controlsPath")),
        )

        assertTrue(all.any { it.endsWith("tricks.json") }, "without a filter every data file is offered: $all")
        assertTrue(characters.any { it.endsWith("rider.character.json") }, "$characters")
        assertTrue(characters.all { it.endsWith(".character.json", ignoreCase = true) }, "$characters")
    }
}
