package com.pafoid.skate.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pafoid.skate.android.game.PackedGame
import com.pafoid.skate.android.game.PlayerModule
import com.pafoid.skate.android.scripts.DexModuleLoader
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.serialization.MissingComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Component
import dalvik.system.InMemoryDexClassLoader
import kotlinx.serialization.PolymorphicSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShowcaseModuleTest {
    private val testApk = PlayerFiles(InstrumentationRegistry.getInstrumentation().context)

    @Test
    fun showcaseModule_registersFromDex_andItsComponentDecodes() {
        val source = checkNotNull(testApk.openPack(PACK)) { "the test APK carries $PACK, stored" }
        source.use {
            val serializer = Serializer()
            val game = PackedGame.read(source, serializer)
            val info = PackedGameModule.decode(checkNotNull(game.readBytes(PackedGameModule.INFO_PATH)) { "the showcase pack has a module" })
            assertTrue("the module's dex is a test asset", testApk.readAsset(PlayerModule.artifactPath(DexModuleLoader)) != null)

            val host = checkNotNull(
                PlayerModule.register(game.project.name, game::readBytes, testApk::readAsset, serializer, LoggerService(), DexModuleLoader),
            ) { "the module registers from its dex" }
            try {
                assertEquals(info.entry, host.entry)
                if (info.entry == PROBE_ENTRY) {
                    val probe = serializer.json.decodeFromString(PolymorphicSerializer(Component::class), """{"type":"$PROBE_COMPONENT","label":"dex"}""")
                    assertFalse("the module's component type is registered", probe is MissingComponent)
                    assertEquals(PROBE_COMPONENT, probe.javaClass.name)
                    assertTrue("loaded from dex in memory: ${probe.javaClass.classLoader}", probe.javaClass.classLoader is InMemoryDexClassLoader)
                }
            } finally {
                host.close()
            }
        }
    }

    companion object {
        const val PACK = "showcase.bin"
        const val PROBE_ENTRY = "androidprobe.ProbeModule"
        const val PROBE_COMPONENT = "androidprobe.ProbeComponent"
        const val PROBE_SYSTEM = "androidprobe.ProbeSystem"

        fun moduleEntry(files: PlayerFiles): String? = checkNotNull(files.openPack(PACK)).use { source ->
            PackedGame.read(source, Serializer()).readBytes(PackedGameModule.INFO_PATH)?.let(PackedGameModule::decode)?.entry
        }
    }
}
