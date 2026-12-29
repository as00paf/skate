package com.pafoid.skate.engine.assets.project

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.meta.AssetId
import com.pafoid.skate.engine.assets.meta.AssetMeta
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ReferenceSearchTest {
    @TempDir
    lateinit var dir: File

    private var searches = 0
    private val root by lazy { File(dir, "Game").absoluteFile.also { ProjectLayout.create(it) } }
    private val witness by lazy { model("witness").also { AssetMeta.readOrCreate(it) } }
    private val paths by lazy {
        AssetPaths().apply {
            projectRoot = root
            val counted = witness
            readSidecar = { file ->
                if (file == counted) searches++
                AssetMeta.read(file)
            }
        }
    }

    private fun model(name: String): File =
        File(root, "Assets/Models/$name.obj").apply { parentFile.mkdirs(); writeText("v 0 0 0\n") }

    private fun sceneText(references: List<String>): String {
        val scene = Scene("Main")
        references.forEach { scene.addChild(GameObject(it).addComponent(RenderComponent(`3dModel`(it)))) }
        return Serializer(AssetPaths().apply { projectRoot = root }).encodeFile(FileKind.SCENE, scene)
    }

    private fun openedModels(text: String): List<String> =
        Serializer(paths).decodeFile<Scene>(FileKind.SCENE, text).children
            .map { it.getComponent<RenderComponent>().orFail().model.orFail().path }

    @Test
    fun Scene_ManyUnknownGuids_SearchesTheProjectOnce_AndFindsAFileThatAppearsLater() {
        val guids = List(50) { AssetId.generate().value }
        val text = sceneText(guids)

        assertEquals(guids, openedModels(text))
        guids.forEach { assertEquals(null, paths.pathOf(it)) }
        assertEquals(1, searches)

        val late = model("late").also { AssetMeta.write(it, AssetMeta(guid = AssetId(guids[7]))) }
        assertEquals(guids.toMutableList().also { it[7] = late.path }, openedModels(text))
        assertEquals(2, searches)
    }

    @Test
    fun Scene_ManyFilesDeletedWhileTheProjectIsOpen_SearchesOnce_AndFindsAFileThatIsBack() {
        val files = List(10) { model("m$it") }
        val text = sceneText(files.map { it.path })
        assertEquals(files.map { it.path }, openedModels(text))
        val guids = files.map { AssetMeta.read(it).orFail().guid.value }
        files.forEach(File::delete)
        searches = 0

        assertEquals(guids, openedModels(text))
        guids.forEach { assertEquals(null, paths.pathOf(it)) }
        assertEquals(1, searches)

        model("m3")
        assertEquals("Assets/Models/m3.obj", paths.pathOf(guids[3]))
    }
}
