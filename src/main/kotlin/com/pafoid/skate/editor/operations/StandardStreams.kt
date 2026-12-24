package com.pafoid.skate.editor.operations

import java.nio.charset.Charset

object StandardStreams {
    fun charsetOf(stream: String, property: (String) -> String? = System::getProperty): Charset {
        val console = property("sun.$stream.encoding")
            ?: property("$stream.encoding")?.takeIf { it != property("native.encoding") }
        return console?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
    }
}
