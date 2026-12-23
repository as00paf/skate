package com.pafoid.skate.engine.core

import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.SceneSun
import com.pafoid.skate.engine.ecs.systems.DebrisSystem
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import java.lang.ref.WeakReference

/** A destroyed engine leaves nothing of itself in statics, so it can be collected while the process lives on. */
class EngineReleaseTest {
    @AfterEach
    fun tearDown() {
        CharacterConfigs.reader = null
        DebrisSettings.applyQuality("HIGH")
    }

    @Test
    fun Destroy_ClearsTheCharacterConfigReader_ButKeepsANewerEngines() {
        val older = Engine()
        assertNotNull(CharacterConfigs.reader)
        val newer = Engine()
        val newerReader = CharacterConfigs.reader
        older.destroy()
        assertSame(newerReader, CharacterConfigs.reader, "the older engine leaves the newer one's reader")
        newer.destroy()
        assertNull(CharacterConfigs.reader)
    }

    @Test
    fun ADestroyedEngine_CanBeCollected() {
        val engine = destroyedEngine()
        collect(engine)
        assertNull(engine.get(), "a static still reaches the destroyed engine")
    }

    @Test
    fun Destroy_RunsEveryDestroyActionOnce_ThoughOneFails() {
        val ran = ArrayList<String>()
        val engine = Engine()
        engine.onDestroy { ran += "first"; error("broken action") }
        engine.onDestroy { ran += "second" }
        engine.destroy()
        engine.destroy()
        assertEquals(listOf("first", "second"), ran)
    }

    @Test
    fun DestroyedDebrisSystem_IsDetached_AndAnotherAttachedOneStays() {
        val first = DebrisSettings.attach(DebrisSystem())
        val second = DebrisSettings.attach(DebrisSystem())
        first.destroy()
        DebrisSettings.applyQuality("LOW")
        assertEquals(96, second.maxActiveDebris, "the attached system still follows the quality")
        second.destroy()
        DebrisSettings.applyQuality("MEDIUM")
        assertEquals(96, second.maxActiveDebris, "a destroyed system no longer does")
    }

    @Test
    fun SceneSunForget_DropsTheCachedScene() {
        val scene = sceneWithCachedSun()
        SceneSun.forget()
        collect(scene)
        assertNull(scene.get(), "the sun cache still holds the scene")
    }

    private fun destroyedEngine(): WeakReference<Engine> {
        val engine = Engine()
        engine.destroy()
        return WeakReference(engine)
    }

    private fun sceneWithCachedSun(): WeakReference<Scene> {
        val scene = SceneSun.addDefaults(Scene("S"))
        assertNotNull(SceneSun.of(scene))
        return WeakReference(scene)
    }

    private fun collect(ref: WeakReference<*>) {
        repeat(GC_ATTEMPTS) {
            if (ref.get() == null) return
            System.gc()
            Thread.sleep(20)
        }
    }

    private companion object {
        const val GC_ATTEMPTS = 50
    }
}
