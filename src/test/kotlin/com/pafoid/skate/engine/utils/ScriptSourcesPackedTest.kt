package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/** Exports pack the sources of every script host (Kotlin, Lua, TypeScript/JavaScript), not only `.kts`. */
class ScriptSourcesPackedTest {
    @TempDir
    lateinit var dir: File

    private val scripts = listOf("Move.kts", "Picker.lua", "Hud.ts", "Util.js")

    private fun project(): Project {
        scripts.forEach { File(dir, "Assets/Scripts/$it").apply { parentFile.mkdirs(); writeText("-- $it") } }
        val picker = File(dir, "Assets/Scripts/Picker.lua")
        val scene = Scene("Main").apply { addChild(GameObject("Picker").addComponent(ScriptComponent(picker.absolutePath))) }
        val sceneFile = File(dir, "Scenes/Main.scene").apply { parentFile.mkdirs() }
        sceneFile.writeText(Serializer(AssetPaths().apply { projectRoot = dir.absoluteFile }).encodeFile(FileKind.SCENE, scene))
        val file = File(dir, "Game.skateproject").apply { writeText("{}") }
        return Project(name = "Game", projectPath = file.absolutePath, defaultScene = sceneFile.absolutePath, scenesPath = listOf(sceneFile.absolutePath))
    }

    @Test
    fun ReferencedPack_HasEveryScriptSource() {
        val names = AssetsPacker(LoggerService()).selectFiles(project()).map { it.name }

        scripts.forEach { assertTrue(it in names, "$it in $names") }
    }

    @Test
    fun FullPack_HasEveryScriptSource() {
        val names = AssetsPacker(LoggerService()).selectFiles(project(), onlyReferenced = false).map { it.name }

        scripts.forEach { assertTrue(it in names, "$it in $names") }
    }

    @Test
    fun TheHostsExtensions_AreTheOnesPacked() {
        assertEquals(setOf("kts", "ts", "js", "lua"), ScriptLanguage.ALL_EXTENSIONS)
    }
}
