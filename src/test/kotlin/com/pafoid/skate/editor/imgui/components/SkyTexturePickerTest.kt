package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.SetComponentFieldCommand
import com.pafoid.skate.editor.events.ComponentFieldAction
import com.pafoid.skate.engine.assets.project.AssetFolder
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.AssetsManager
import com.pafoid.skate.engine.assets.loading.FakeAssetCodec
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** REN-46: the sky / HDRI picker loads the picked or dropped file in the editor, and each change is one undo step. */
class SkyTexturePickerTest {
    @TempDir
    lateinit var project: File

    private val paths by lazy { AssetPaths().apply { projectRoot = project } }
    private val assets by lazy { AssetsManager(Serializer(paths), mockk<LoggerService>(relaxed = true), FakeAssetCodec()) }

    private fun hdri(name: String) = "Assets/Textures/$name".also { File(project, it).apply { parentFile.mkdirs(); writeBytes(ByteArray(4)) } }

    /** Runs [edit] as the editor's handler does: one field command, executed now, undone by the caller. */
    private fun run(edit: ComponentFieldAction.Set) = SetComponentFieldCommand(edit.component, edit.field, edit.value).also { it.execute() }

    @Test
    fun PickedHdri_LoadsFromTheProject_AndUndoRestoresTheOldSky() {
        val old = Texture(filePath = "engine:Textures/sky_hdri.png")
        val env = EnvironmentComponent(skyTexture = old)
        val path = hdri("sunset.hdr")
        // The pack-only resolver the picker used before finds nothing in the editor, so a pick did nothing
        assertNull(assets.resolveTexture(path))

        val edit = env.skyTextureEdit(assets.getTexture(path)).also(::assertNotNull)!!
        val command = run(edit)
        assertEquals(File(project, path).canonicalFile, File(env.skyTexture!!.filePath!!).canonicalFile)
        assertEquals(path, paths.relativize(env.skyTexture!!.filePath!!), "the scene save writes it back project-relative")
        command.undo()
        assertSame(old, env.skyTexture)
    }

    @Test
    fun PickingTheCurrentSkyAgain_IsNoEdit() {
        val path = hdri("noon.hdr")
        val env = EnvironmentComponent(skyTexture = assets.getTexture(path))
        assertNull(env.skyTextureEdit(assets.getTexture(path)), "no empty undo step")
    }

    @Test
    fun ClearingTheSky_IsOneUndoableEdit() {
        val sky = Texture(filePath = "Assets/Textures/noon.hdr")
        val env = EnvironmentComponent(skyTexture = sky)
        val command = run(env.skyTextureEdit(null)!!)
        assertNull(env.skyTexture)
        command.undo()
        assertSame(sky, env.skyTexture)
    }

    @Test
    fun DroppedFiles_OnlyTexturesAndHdrisAreAccepted() {
        assertEquals("Assets/Textures/sunset.hdr", AssetRefs.dropValue(AssetFolder.TEXTURES, "Assets/Textures/sunset.hdr"))
        assertEquals("engine:Textures/sky_hdri.png", AssetRefs.dropValue(AssetFolder.TEXTURES, "engine:Textures/sky_hdri.png"))
        assertNull(AssetRefs.dropValue(AssetFolder.TEXTURES, "Assets/Models/board.fbx"))
        assertNull(AssetRefs.dropValue(AssetFolder.TEXTURES, "Assets/Sounds/wind.ogg"))
    }
}
