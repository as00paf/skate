package com.pafoid.skate.engine.platform

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LwjglNativesTest {
    @TempDir
    lateinit var root: File

    @Test
    fun `LwjglNatives_HeldFolder_IsNotSharedAndIsReusedOnceReleased`() {
        val first = checkNotNull(LwjglNatives.claimFolder(root))
        val second = checkNotNull(LwjglNatives.claimFolder(root))
        try {
            assertEquals(listOf("0", "1"), listOf(first.dir.name, second.dir.name))
            first.lock.channel().close()
            val third = checkNotNull(LwjglNatives.claimFolder(root))
            third.lock.channel().close()
            assertEquals(first.dir, third.dir)
        } finally {
            second.lock.channel().close()
        }
    }

    @Test
    fun `LwjglNatives_UnwritableRoot_ClaimsNothing`() {
        val file = File(root, "file").apply { writeText("x") }
        assertNull(LwjglNatives.claimFolder(File(file, "lwjgl")))
    }
}
