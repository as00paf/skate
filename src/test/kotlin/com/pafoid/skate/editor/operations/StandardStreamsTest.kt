package com.pafoid.skate.editor.operations

import java.nio.charset.Charset
import kotlin.test.Test
import kotlin.test.assertEquals

class StandardStreamsTest {
    private fun charset(vararg properties: Pair<String, String>) =
        StandardStreams.charsetOf("stdout", mapOf("native.encoding" to "Cp1252", *properties)::get)

    @Test
    fun PipedOutput_IsUtf8_OnEveryJava() {
        assertEquals(Charsets.UTF_8, charset())
        assertEquals(Charsets.UTF_8, charset("stdout.encoding" to "Cp1252"))
    }

    @Test
    fun ConsoleOutput_KeepsTheConsoleCodePage() {
        assertEquals(Charset.forName("IBM437"), charset("sun.stdout.encoding" to "cp437"))
        assertEquals(Charset.forName("IBM850"), charset("stdout.encoding" to "cp850"))
    }
}
