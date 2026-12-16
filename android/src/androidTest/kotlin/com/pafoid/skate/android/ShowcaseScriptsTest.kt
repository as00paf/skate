package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.PackedGame
import com.pafoid.skate.android.scripts.DexScriptLoader
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.PrecompiledScripts
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.utils.AssetsResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The FeatureShowcase's scripts run on ART as an exported game runs them: its five Kotlin scripts (four .kts and the instructions') from the dex files
 * the build made of the pack's jars (`ScriptDexer`, test assets beside `showcase.bin`), loaded in memory with no
 * compiler; its Lua script through LuaJ's interpreter. The desktop's `FeatureShowcaseExportedScriptsTest` checks the
 * same scripts from the jars.
 */
@RunWith(AndroidJUnit4::class)
class ShowcaseScriptsTest {
    private val testApk = PlayerFiles(InstrumentationRegistry.getInstrumentation().context)

    @Test
    fun showcaseScripts_runFromDexAndLuaJ_withoutErrors() {
        val source = checkNotNull(testApk.openPack(PACK)) { "the test APK carries $PACK, stored" }
        source.use {
            val game = PackedGame.read(source, Serializer())
            val paths = AssetPaths().apply {
                pack = AssetsResolver(Serializer(), LoggerService()).also { r -> r.initialize(game.atlas, source, game.headerSize) }
            }
            val index = PrecompiledScripts.decodeIndex(checkNotNull(paths.readBytes(PrecompiledScripts.INDEX_PATH)))
            assertEquals("the showcase's four .kts scripts and the instructions' one: $index", 5, index.size)
            index.keys.forEach { key ->
                val dex = PrecompiledScripts.artifactPath(key, DexScriptLoader.extension)
                assertTrue("$dex is a test asset", testApk.readAsset(dex) != null)
            }

            val serializer = Serializer(paths)
            val scene = serializer.decodeFile<Scene>(FileKind.SCENE, checkNotNull(paths.readText(game.project.defaultScene)))
            val components = scripted(scene)
            assertEquals(SCRIPTS, components.map { it.path.substringAfterLast('/') }.toSet())

            val kotlin = DexScriptLoader.host(paths::readBytes, testApk::readAsset)
            val lua = LuaScriptHost()
            val errors = mutableListOf<ScriptError>()
            val runtime = ScriptRuntime(
                ScriptHostRegistry().apply { register(kotlin); register(lua) },
                sceneRoot = { scene },
                onError = { e -> errors += e },
                readSource = paths::readText,
            )
            repeat(3) { runtime.update(components, 1f / 60f) }
            runtime.stop()

            assertEquals(emptyList<ScriptError>(), errors)
            assertEquals("Kotlin scripts loaded from dex", 5, kotlin.precompiledLoads)
            assertEquals("Lua scripts compiled by LuaJ", 1, lua.compilations)
            assertFalse(runtime.isCompiling)
        }
    }

    private fun scripted(root: GameObject): List<ScriptComponent> =
        listOfNotNull(root.getComponent<ScriptComponent>()?.also { it.init(root) }) + root.children.flatMap(::scripted)

    private companion object {
        const val PACK = "showcase.bin"

        /** The default scene's scripts, as the desktop's `FeatureShowcaseExportedScriptsTest` lists them. */
        val SCRIPTS = setOf(
            "ShowcaseSeed.kts", "ShowcaseInput.kts", "ShowcaseVehicle.kts", "ShowcaseHud.kts", "ShowcasePicker.lua",
            "instructions.kts",
        )
    }
}
