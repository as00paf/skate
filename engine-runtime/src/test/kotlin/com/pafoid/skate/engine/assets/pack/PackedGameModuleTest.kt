package com.pafoid.skate.engine.assets.pack

import com.pafoid.skate.engine.assets.serialization.FileKind
import com.pafoid.skate.engine.assets.serialization.OutdatedSchemaException
import com.pafoid.skate.engine.assets.serialization.UnsupportedSchemaException
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class PackedGameModuleTest {
    private val info = PackedGameModule.Info("game.MyGame", "abc123")

    @Test
    fun EncodeDecode_RoundTripsWithTheCurrentSchema() {
        val bytes = PackedGameModule.encode(info)
        assertEquals(info, PackedGameModule.decode(bytes))
        assert(bytes.toString(Charsets.UTF_8).contains("\"schema\":${FileKind.GAME_MODULE.currentSchema}"))
    }

    @Test
    fun Decode_OlderSchema_FailsWithOutdatedSchema() {
        val old = """{"schema":0,"entry":"game.MyGame","key":"abc123"}""".toByteArray()
        val e = assertThrows<OutdatedSchemaException> { PackedGameModule.decode(old) }
        assertEquals(FileKind.GAME_MODULE, e.kind)
        assertEquals(0, e.found)
        // No schema field at all is version 0, too.
        assertThrows<OutdatedSchemaException> { PackedGameModule.decode("""{"entry":"game.MyGame","key":"abc123"}""".toByteArray()) }
    }

    @Test
    fun Decode_NewerSchema_FailsWithUnsupportedSchema() {
        val newer = """{"schema":${FileKind.GAME_MODULE.currentSchema + 1},"entry":"game.MyGame","key":"abc123"}""".toByteArray()
        assertThrows<UnsupportedSchemaException> { PackedGameModule.decode(newer) }
    }

    @Test
    fun Inputs_WriteTheJarAndInfoUnderSkateCode() {
        val jar = byteArrayOf(1, 2, 3)
        val inputs = PackedGameModule.inputs(jar, info).associateBy { it.relativePath }
        assertEquals(setOf("skate/code/module.jar", "skate/code/module.json"), inputs.keys)
        assertArrayEquals(jar, inputs.getValue(PackedGameModule.JAR_PATH).bytes)
    }

    @Test
    fun Read_PackWithoutModule_IsNull_AndMissingJarFails() {
        assertNull(PackedGameModule.read { null })
        val infoOnly = mapOf(PackedGameModule.INFO_PATH to PackedGameModule.encode(info))
        assertThrows<IllegalStateException> { PackedGameModule.read(infoOnly::get) }
        val both = infoOnly + (PackedGameModule.JAR_PATH to byteArrayOf(9))
        val read = PackedGameModule.read(both::get)!!
        assertEquals(info, read.info)
        assertArrayEquals(byteArrayOf(9), read.jar)
    }
}
