package com.pafoid.skate.engine.utils

import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest

/** Lower-case hex digests (SHA-256, SHA-1, MD5) of bytes, text (UTF-8) and files. Files are streamed. */
object Hashing {
    private const val SHA_256 = "SHA-256"
    private const val SHA_1 = "SHA-1"
    private const val MD5 = "MD5"

    fun sha256(bytes: ByteArray): String = hex(MessageDigest.getInstance(SHA_256).digest(bytes))

    fun sha256(text: String): String = sha256(text.toByteArray())

    fun sha256(file: File): String = file.inputStream().use { digest(SHA_256, it) }

    fun sha1(text: String): String = hex(MessageDigest.getInstance(SHA_1).digest(text.toByteArray()))

    fun md5(file: File): String = file.inputStream().use { digest(MD5, it) }

    /** Copies [source] to [target] in one streamed pass and returns the SHA-256 of the copied bytes. */
    fun copyWithSha256(source: File, target: File): String {
        val digest = MessageDigest.getInstance(SHA_256)
        DigestInputStream(source.inputStream(), digest).use { input -> target.outputStream().use { input.copyTo(it) } }
        return hex(digest.digest())
    }

    private fun digest(algorithm: String, input: InputStream): String {
        val digest = MessageDigest.getInstance(algorithm)
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
