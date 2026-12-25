package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AudioComponent
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.render.material.MaterialAsset
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.templates.EmptyTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

private const val MODEL = "Assets/Models/crate.obj"
private const val COLOR = "Assets/Textures/color.png"
private const val METAL = "Assets/Textures/metal.png"
private const val MATERIAL = "Assets/Materials/metal.skmat"
private const val SOUND = "Assets/Sounds/horn.wav"
private const val FONT = "Assets/Fonts/sign.ttf"

class MissingAssetsTest {
    private val dir = createTempDirectory("skate-missing-assets").toFile()
    private val project: File = run {
        val settings = NewProjectSettings(template = EmptyTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        File(ProjectCreator(Serializer()).create("Lost", dir, settings, prefabs).getOrThrow().projectPath).parentFile
    }
    private lateinit var scene: String

    @BeforeEach
    fun useEachKindOfFile() {
        File("assets/Models/cube.obj").copyTo(File(project, MODEL))
        listOf(COLOR, METAL, SOUND, FONT).forEach { File(project, it).apply { parentFile.mkdirs() }.writeText("x") }
        val session = headlessEditorSession(project)
        fun path(asset: String) = File(project, asset).absolutePath
        fun textured(texture: String) = Material(baseColorTexture = Texture(filePath = path(texture)))
        fun render(material: Material?) = RenderComponent(`3dModel`(path(MODEL)), material)
        val metal = MaterialAsset.from(textured(METAL), paths = session.engine.serializer.assetPaths)
        metal.save(File(project, MATERIAL).apply { parentFile.mkdirs() })
        val main = session.scenes.first().also { scene = it.name }
        val yard = GameObject("Yard").addComponent(render(textured(COLOR)))
        yard.addChild(GameObject("Rail").addComponent(render(null).apply { materialPath = path(MATERIAL) }))
        main.addChild(yard)
        main.addChild(GameObject("Horn").addComponent(AudioComponent(soundFilePath = path(SOUND))))
        main.addChild(GameObject("Sign").addComponent(WorldTextComponent().apply { fontPath = path(FONT) }))
        main.isDirty = true
        session.save()
        session.close()
    }

    @AfterEach
    fun cleanup() {
        dir.deleteRecursively()
    }

    private fun warnings(): List<String> {
        val session = headlessEditorSession(project)
        val result = QueryOps.validate.invoke(session, JsonObject(emptyMap())) as OpResult.Ok
        session.close()
        return result.data.jsonObject.getValue("warnings").jsonArray.map { it.jsonPrimitive.content }
            .filter { it.startsWith("Missing asset") }
    }

    private fun users(asset: String) = when (asset) {
        MODEL -> "Yard in $scene, Yard/Rail in $scene"
        COLOR -> "Yard in $scene"
        METAL, MATERIAL -> "Yard/Rail in $scene"
        SOUND -> "Horn in $scene"
        else -> "Sign in $scene"
    }

    @Test
    fun Validate_GivesOneWarningPerRemovedFile_NamingItsUsers() {
        assertEquals(emptyList<String>(), warnings())
        listOf(MODEL, COLOR, METAL, MATERIAL, SOUND, FONT).forEach { asset ->
            val file = File(project, asset)
            val sidecar = AssetMeta.sidecarOf(file)
            val guid = checkNotNull(AssetMeta.read(file)).guid.value
            val content = file.readBytes()
            val meta = sidecar.readBytes()

            file.delete()
            assertEquals(listOf("Missing asset: $asset, used by ${users(asset)}"), warnings())
            sidecar.delete()
            assertEquals(listOf("Missing asset: $guid, used by ${users(asset)}"), warnings())

            file.writeBytes(content)
            sidecar.writeBytes(meta)
        }
        assertEquals(emptyList<String>(), warnings())
    }
}
