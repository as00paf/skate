package com.pafoid.skate.engine.assets.serialization

import java.security.MessageDigest

/**
 * The text an open document last had in common with its file, read or written. A file that holds another text was
 * changed by another program. Line endings do not count: Git may change them.
 */
class FileVersion(text: String) {
    @Volatile
    private var digest = digestOf(text)

    fun record(text: String) {
        digest = digestOf(text)
    }

    fun differsFrom(text: String): Boolean = !digest.contentEquals(digestOf(text))

    private fun digestOf(text: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(text.replace("\r\n", "\n").toByteArray(Charsets.UTF_8))
}
