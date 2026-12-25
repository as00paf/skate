package com.pafoid.skate.editor.project

import com.pafoid.skate.engine.assets.meta.AssetMeta
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class AssetUsersTest {
    @TempDir
    lateinit var project: File

    private fun file(path: String, text: String = "x") =
        File(project, path).apply { parentFile.mkdirs() }.apply { writeText(text) }

    private fun users(target: File, unsaved: Map<File, String> = emptyMap()) = AssetUsers.find(project, target, unsaved)

    @Test
    fun Find_ByGuidOrPath_ScenesFirst() {
        val model = file("Assets/Models/chair.obj")
        val guid = AssetMeta.readOrCreate(model).guid.value
        file("Assets/Prefabs/Chair.prefab", """{"model":"Assets/Models/chair.obj"}""")
        file("Scenes/Main.scene", """{"model":"$guid"}""")
        file("Scenes/Other.scene", """{"model":"Assets/Models/other/chair.obj"}""")
        file("Assets/Scripts/spawn.kts", """spawn("Assets/Models/chair.obj")""")
        file(".skate/cache/old.json", """{"model":"$guid"}""")
        file("Builds/copy.json", """{"model":"$guid"}""")

        val expected = listOf("Scenes/Main.scene", "Assets/Prefabs/Chair.prefab", "Assets/Scripts/spawn.kts")
        assertEquals(expected, users(model))
        assertEquals(emptyList<String>(), users(file("Assets/Models/unused.obj")))
    }

    @Test
    fun Find_TheModelThatNamesATexture_ButNotInsideADeletedFolder() {
        file("Assets/Models/chair.obj", "mtllib chair.mtl")
        file("Assets/Models/chair.mtl", "map_Kd wood.png")
        val texture = file("Assets/Models/wood.png")

        assertEquals(listOf("Assets/Models/chair.mtl", "Assets/Models/chair.obj"), users(texture))
        assertEquals(emptyList<String>(), users(texture.parentFile))
        file("Scenes/Main.scene", """{"model":"Assets/Models/chair.obj"}""")
        assertEquals(listOf("Scenes/Main.scene"), users(texture.parentFile))
    }

    @Test
    fun Find_ReadsAnUnsavedSceneInsteadOfItsFile() {
        val sound = file("Assets/Sounds/beep.wav")
        val names = """{"sound":"Assets/Sounds/beep.wav"}"""
        val scene = file("Scenes/Main.scene", names)
        val new = File(project, "Scenes/New.scene")

        assertEquals(listOf("Scenes/New.scene"), users(sound, mapOf(scene to "{}", new to names)))
    }

    @Test
    fun Find_AFolderAssetNamedAsAWhole() {
        val part = file("Assets/Terrain/hill.skterrain/terrain.json", "{}")
        val id = AssetMeta.readOrCreate(part.parentFile).guid.value
        file("Scenes/Main.scene", """{"terrain":"$id"}""")

        assertEquals(listOf("Scenes/Main.scene"), users(part.parentFile))
        assertEquals(listOf("Scenes/Main.scene"), users(part))
    }
}
