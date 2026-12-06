package com.pafoid.skate.editor.imgui.components

import com.pafoid.skate.editor.commands.objects.SetComponentFieldCommand
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.data.Sprite
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.ecs.components.DirectionalLightComponent
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.SpriteRenderer
import kotlinx.serialization.serializer
import org.joml.Vector2f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** REN-50: light, environment, render and sprite inspector gaps (QA-20). */
class RenderInspectorGapsTest {

    @TempDir
    lateinit var dir: File

    @Test
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class) // descriptor element names
    fun DirectionalLight_LightSpaceMatrixIsRuntimeOnly() {
        val descriptor = serializer<DirectionalLightComponent>().descriptor
        val names = (0 until descriptor.elementsCount).map(descriptor::getElementName)
        assertFalse("lightSpaceMatrix" in names, "computed every frame by the shadow pass; never saved")
    }

    @Test
    fun SkyTexture_PickIsOneUndoableFieldEdit() {
        val env = EnvironmentComponent()
        val field = EnvironmentComponent::class.java.getDeclaredField("skyTexture")
        val sky = Texture(filePath = "Assets/Textures/sky.hdr")
        val command = SetComponentFieldCommand(env, field, sky)
        command.execute()
        assertSame(sky, env.skyTexture)
        command.undo()
        assertNull(env.skyTexture)
    }

    @Test
    fun Sprite_WithTexture_CopiesCoordinatesAndSize() {
        val sprite = Sprite(Texture(filePath = "a.png"), arrayOf(Vector2f(0.5f, 0.5f), Vector2f(1f, 0f), Vector2f(0f, 0f), Vector2f(0f, 1f)))
        sprite.width = 32f
        sprite.height = 16f
        val next = sprite.withTexture(Texture(filePath = "b.png"))
        assertEquals("b.png", next.texture?.filePath)
        assertEquals(Vector2f(0.5f, 0.5f), next.texCoords[0])
        assertNotSame(sprite.texCoords[0], next.texCoords[0], "deep copy: undo keeps the old coordinates")
        assertEquals(32f, next.width)
        assertEquals(16f, next.height)

        val renderer = SpriteRenderer(sprite = sprite)
        val command = SetComponentFieldCommand(renderer, SpriteRenderer::class.java.getDeclaredField("sprite"), next)
        command.execute()
        assertSame(next, renderer.sprite)
        command.undo()
        assertSame(sprite, renderer.sprite)
    }

    @Test
    fun MaterialFile_ResolvesProjectPaths_AndRejectsMissingFiles() {
        val paths = AssetPaths().apply { projectRoot = dir }
        val file = File(dir, "Assets/Materials/Gold.skmat").apply { parentFile.mkdirs(); writeText("{}") }
        assertEquals(file.absolutePath, materialFile(paths, "Assets/Materials/Gold.skmat"))
        assertEquals(file.absolutePath, materialFile(paths, file.absolutePath))
        assertNull(materialFile(paths, "Assets/Materials/Missing.skmat"))
    }
}
