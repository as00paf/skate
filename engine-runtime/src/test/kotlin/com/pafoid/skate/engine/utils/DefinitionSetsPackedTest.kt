package com.pafoid.skate.engine.utils

import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.project.ProjectLayout
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.gameplay.currency.CurrencySet
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.project.Project
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.ByteBuffer

class DefinitionSetsPackedTest {
    @TempDir
    lateinit var dir: File

    private val project get() = File(dir, "Game")
    private val skillsPath = ProjectLayout.assetPath("Data/${SkillSet.FILE_NAME}")
    private val skills = SkillSet(
        trees = listOf(SkillTree("agility", "skill.tree.agility", icon = "Assets/Icons/agility.png")),
        skills = listOf(
            SkillDefinition("dash", "agility", "skill.dash", "skill.dash.description", icon = "Assets/Icons/dash.png"),
        ),
    )

    private fun write(path: String, text: String) = File(project, path).apply { parentFile.mkdirs() }.writeText(text)

    private fun saveProject(): Project {
        listOf("agility", "dash", "coin", "unused").forEach { write("Assets/Icons/$it.png", it) }
        write(skillsPath, skills.encode())
        write(
            ProjectLayout.assetPath("Data/game.${CurrencySet.EXTENSION}"),
            """{"currencies":[{"id":"coins","nameKey":"n","icon":"Assets/Icons/coin.png"}]}""",
        )
        val sceneFile = File(project, "Scenes/Main.scene")
        val serializer = Serializer(AssetPaths().apply { projectRoot = project.absoluteFile })
        write("Scenes/Main.scene", serializer.encodeFile(FileKind.SCENE, Scene("Main")))
        write("Game.skateproject", "{}")
        return Project(
            name = "Game",
            projectPath = File(project, "Game.skateproject").absolutePath,
            defaultScene = sceneFile.absolutePath,
            scenesPath = listOf(sceneFile.absolutePath),
        )
    }

    private fun packedPaths(): AssetPaths {
        val packer = AssetsPacker(mockk<LoggerService>(relaxed = true), File(dir, "no-strings"), importCache = { null })
        assertTrue(packer.pack(saveProject(), cookTextures = false))
        val bin = File(project, "${AssetsPacker.BUILDS_DIR}/${AssetsPacker.BIN_FILE}").readBytes()
        project.deleteRecursively()
        val header = ByteBuffer.wrap(bin, 0, Int.SIZE_BYTES).int + Int.SIZE_BYTES
        val atlas = Serializer().decode<Atlas>(bin.copyOfRange(Int.SIZE_BYTES, header).toString(Charsets.UTF_8))
        return AssetPaths().apply {
            pack = AssetsResolver(Serializer(), mockk(relaxed = true)).also { it.initialize(atlas, bin, header) }
        }
    }

    @Test
    fun Pack_FindsTheGameSkillsByName() {
        val text = packedPaths().readText(skillsPath)

        assertEquals(skills, text?.let(SkillSet::decode))
    }

    @Test
    fun ReferencedPack_HasTheIconsOnlyADefinitionSetNames() {
        val names = AssetsPacker(LoggerService()).selectFiles(saveProject()).map { it.name }

        listOf("agility.png", "dash.png", "coin.png").forEach { assertTrue(it in names, "$it in $names") }
        assertFalse("unused.png" in names, "$names")
    }

    @Test
    fun FullPack_HasTheGameSkills() {
        val names = AssetsPacker(LoggerService()).selectFiles(saveProject(), onlyReferenced = false).map { it.name }

        assertTrue(SkillSet.FILE_NAME in names, "$names")
    }
}
