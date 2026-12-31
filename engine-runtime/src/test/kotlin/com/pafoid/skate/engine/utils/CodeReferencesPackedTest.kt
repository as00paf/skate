package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.AssetRegistry
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.testing.orFail
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.io.File

class CodeReferencesPackedTest {
    @TempDir
    lateinit var dir: File

    private fun write(path: String, text: String) =
        File(dir, path).apply { parentFile.mkdirs() }.also { it.writeText(text) }

    private fun packed(excluded: Set<String> = emptySet()): Set<String> {
        val scene = write("Scenes/Main.scene", "{}")
        val file = write("Game.skateproject", "{}")
        val project = Project(
            name = "Game", projectPath = file.absolutePath, defaultScene = scene.absolutePath,
            scenesPath = listOf(scene.absolutePath),
        )
        return AssetsPacker(LoggerService()).selectFiles(project, excludedScenes = excluded)
            .map { it.relativeTo(dir.canonicalFile).invariantSeparatorsPath }.toSet()
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|', quoteCharacter = '#',
        textBlock = """
            Assets/Scripts/A.kts | val rock = "Assets/Prefabs/Rock.prefab"
            Assets/Scripts/A.kts | val q = '"'; val rock = "Assets/Prefabs/Rock.prefab" // don't
            Assets/Scripts/A.kts | val rock = ${"\"\"\""}Assets/Prefabs/Rock.prefab${"\"\"\""}
            Assets/Scripts/A.lua | local rock = 'Assets/Prefabs/Rock.prefab' -- it's a "rock
            Assets/Scripts/A.lua | local rock = [[Assets/Prefabs/Rock.prefab]]
            Assets/Scripts/A.ts | const rock = `Assets/Prefabs/Rock.prefab`
            Assets/Scripts/A.js | const rock = 'Assets\\Prefabs\\Rock.prefab'
            Code/game/A.kt | val rock = "Assets/Prefabs/Rock.prefab"""",
    )
    fun AnAssetNamedInCode_IsPackedWithWhatItUses(source: String, code: String) {
        write(source, "// don't look at the \" here\n$code\n")
        write("Assets/Prefabs/Rock.prefab", """{"texture":"Assets/Textures/rock.png"}""")
        write("Assets/Textures/rock.png", "png")
        write("Assets/Prefabs/Unused.prefab", "{}")

        val packed = packed()

        assertTrue(packed.containsAll(setOf("Assets/Prefabs/Rock.prefab", "Assets/Textures/rock.png")), "$packed")
        assertTrue("Assets/Prefabs/Unused.prefab" !in packed, "$packed")
        assertEquals(!source.startsWith("Code/"), source in packed)
    }

    @Test
    fun ScenesSoundsAndGuidsNamedInCode_ArePacked_AnExcludedSceneIsNot() {
        write("Assets/Sounds/Bob's hit.ogg", "ogg")
        write("Assets/Textures/wall.png", "png")
        write("Scenes/Second.scene", "{}")
        val test = write("Scenes/Test.scene", "{}")
        val guid = AssetRegistry(dir).also { it.scan() }.idOf("Assets/Textures/wall.png").orFail().value
        write(
            "Assets/Scripts/A.kts",
            """val all = listOf("Assets/Sounds/Bob's hit.ogg", "$guid", "Scenes/Second.scene", "Scenes/Test.scene")""",
        )

        val packed = packed(excluded = setOf(test.absolutePath))

        val named = setOf("Assets/Sounds/Bob's hit.ogg", "Assets/Textures/wall.png", "Scenes/Second.scene")
        assertTrue(packed.containsAll(named), "$packed")
        assertTrue("Scenes/Test.scene" !in packed, "$packed")
    }

    @Test
    fun TheModelAndMaterialAScriptSwapsIn_ArePackedWithWhatTheyUse() {
        write("Assets/Models/gold.obj", "mtllib gold.mtl")
        write("Assets/Models/gold.mtl", "newmtl gold")
        write("Assets/Materials/Gold.skmat", """{"textures":{"baseColor":"Assets/Textures/gold.png"}}""")
        write("Assets/Textures/gold.png", "png")
        write(
            "Assets/Scripts/A.lua",
            "r.setModel('Assets/Models/gold.obj')\nr.setMaterial(\"Assets/Materials/Gold.skmat\")",
        )

        val named = listOf("Models/gold.obj", "Models/gold.mtl", "Materials/Gold.skmat", "Textures/gold.png")
        val packed = packed()
        assertTrue(packed.containsAll(named.map { "Assets/$it" }), "$packed")
    }
}
