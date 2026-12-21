package com.pafoid.skate.cli

import org.junit.jupiter.api.Test
import kotlin.test.assertNotNull

class HostNativesTest {

    @Test
    fun `runtime classpath carries the host's LWJGL natives`() {
        for (library in listOf("lwjgl", "assimp/assimp")) {
            val resource = hostNative(library)
            assertNotNull(javaClass.classLoader.getResource(resource), "$resource is not on the CLI's runtime classpath")
        }
    }

    private fun hostNative(library: String): String {
        val os = System.getProperty("os.name").lowercase()
        val arch = System.getProperty("os.arch").lowercase().let { if (it == "aarch64" || it == "arm64") "arm64" else "x64" }
        val dir = library.substringBeforeLast('/', "")
        val name = library.substringAfterLast('/')
        val (platform, file) = when {
            os.startsWith("windows") -> "windows" to "$name.dll"
            os.startsWith("mac") || os.contains("darwin") -> "macos" to "lib$name.dylib"
            else -> "linux" to "lib$name.so"
        }
        return listOf(platform, arch, "org/lwjgl", dir, file).filter { it.isNotEmpty() }.joinToString("/")
    }
}
