package com.pafoid.skate.android.game

import com.pafoid.skate.engine.assets.pack.ByteArrayPackSource
import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackInput
import com.pafoid.skate.engine.assets.project.FileTypes
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.events.SceneAction
import com.pafoid.skate.engine.project.Project
import com.pafoid.skate.engine.project.ProjectRuntime
import com.pafoid.skate.engine.scripting.runtime.GameScriptGame
import com.pafoid.skate.engine.scripting.runtime.ScriptGameControls
import com.pafoid.skate.engine.ui.FrameRateOption
import com.pafoid.skate.engine.ui.GameSettingsStore
import com.pafoid.skate.engine.utils.AssetInfo
import com.pafoid.skate.engine.utils.Atlas
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FirstSceneTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val engine = Engine()

    @After
    fun tearDown() = ProjectRuntime(engine).reset()

    @Test
    fun open_whileTheSceneOpens_scriptsReadThePlayersSavedSettings() {
        val file = File(folder.root, "game.settings.json")
        GameSettingsStore(file, engine.logger).update {
            it.copy(locale = "fr", masterVolume = 0.3f, options = mapOf(FrameRateOption.OPTION_ID to "120"))
        }
        val scriptGame = GameScriptGame(ScriptGameControls(engine.playerSettings, { engine.gameStrings.locale })) {}
        val read = mutableListOf<List<Any>>()
        engine.eventSystem.subscribe<SceneAction.Opened> {
            read += listOf(it.scene.name, scriptGame.language, scriptGame.masterVolume, scriptGame.frameRate)
        }

        assertTrue(FirstScene.open(engine, packedGame(), GameSettingsStore(file, engine.logger)))

        assertEquals(listOf(listOf<Any>("Start", "fr", 0.3f, "120")), read)
    }

    private fun packedGame(): PackedGame {
        val type = FileTypes.resolve(File(SCENE))
        val scene = engine.serializer.encodeFile(FileKind.SCENE, Scene("Start")).toByteArray()
        val pack = PackBuilder.build("Game", listOf(PackInput(SCENE, SCENE, type.name, scene)))
        val atlas = Atlas()
        atlas["scene"] = pack.manifest.entries.map {
            AssetInfo(type, it.path, it.position, it.storedSize, it.rawSize, it.compressed, it.sha256)
        }
        val project = Project(
            name = "FirstSceneTest",
            projectPath = "Game.skateproject",
            defaultScene = SCENE,
            scenesPath = emptyList(),
        )
        return PackedGame(ByteArrayPackSource(pack.data), atlas, 0, project)
    }

    private companion object {
        const val SCENE = "Scenes/Start.scene"
    }
}
