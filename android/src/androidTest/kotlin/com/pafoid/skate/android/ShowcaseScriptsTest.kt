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
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.PrecompiledScripts
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.ScriptLanguage
import com.pafoid.skate.engine.scripting.runtime.ScriptRuntime
import com.pafoid.skate.engine.utils.AssetsResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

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
            val packed = SceneScripts.of(ScriptLanguage.KOTLIN, game.atlas.values.flatten().map { it.path })
            assertTrue("the showcase's pack carries Kotlin scripts", packed.isNotEmpty())
            val uncooked = packed.filter { PrecompiledScripts.keyOf(checkNotNull(paths.readText(it))) !in index }
            assertEquals("Kotlin scripts of the pack without a precompiled class", emptyList<String>(), uncooked)
            index.keys.forEach { key ->
                val dex = PrecompiledScripts.artifactPath(key, DexScriptLoader.extension)
                assertTrue("$dex is a test asset", testApk.readAsset(dex) != null)
            }

            val serializer = Serializer(paths)
            val scene = serializer.decodeFile<Scene>(FileKind.SCENE, checkNotNull(paths.readText(game.project.defaultScene)))
            scene.linkChildren()
            attachComponents(scene)
            val components = SceneScripts.under(scene)
            val started = components.map { it.path }
            val kotlinScripts = SceneScripts.of(ScriptLanguage.KOTLIN, started)
            val luaScripts = SceneScripts.of(ScriptLanguage.LUA, started)
            assertTrue("the default scene runs Kotlin scripts: $started", kotlinScripts.isNotEmpty())
            assertTrue("the default scene runs Lua scripts: $started", luaScripts.isNotEmpty())

            val kotlin = DexScriptLoader.host(paths::readBytes, testApk::readAsset)
            val lua = LuaScriptHost()
            val errors = mutableListOf<ScriptError>()
            val runtime = ScriptRuntime(
                ScriptHostRegistry().apply { register(kotlin); register(lua) },
                sceneRoot = { scene },
                onError = { e -> errors += e },
                readSource = paths::readText,
            )
            repeat(3) {
                runtime.fixedUpdate(components, 1f / 60f)
                runtime.update(components, 1f / 60f)
            }
            runtime.stop()

            assertEquals(emptyList<ScriptError>(), errors)
            assertEquals("Kotlin scripts loaded from dex", kotlinScripts.size, kotlin.precompiledLoads)
            assertEquals("Lua scripts compiled by LuaJ", luaScripts.distinct().size, lua.compilations)
            assertFalse(runtime.isCompiling)
        }
    }

    private fun attachComponents(root: GameObject) {
        root.components.forEach { it.init(root) }
        root.children.forEach(::attachComponents)
    }

    private companion object {
        const val PACK = "showcase.bin"
    }
}
