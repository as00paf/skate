package com.pafoid.skate.engine.export.android

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.TimeUnit

/**
 * The keystore an APK is signed with. Passwords never go on a command line: [apksigner][ApkTools.sign] reads them
 * from its environment. [debug] is the SDK's debug keystore, which every Android build creates.
 */
class ApkSigning(
    val keystore: File,
    val alias: String,
    val storePassword: CharArray,
    val keyPassword: CharArray = storePassword,
) {
    companion object {
        const val DEBUG_ALIAS = "androiddebugkey"
        private const val DEBUG_PASSWORD = "android"

        /** `$ANDROID_USER_HOME/debug.keystore`, else `~/.android/debug.keystore`, as the Android Gradle plugin makes it. */
        fun debugKeystore(env: (String) -> String? = System::getenv, home: String = System.getProperty("user.home")): File =
            env("ANDROID_USER_HOME")?.takeIf { it.isNotBlank() }?.let { File(it, "debug.keystore") }
                ?: File(home, ".android${File.separator}debug.keystore")

        fun debug(keystore: File = debugKeystore()) = ApkSigning(keystore, DEBUG_ALIAS, DEBUG_PASSWORD.toCharArray())
    }
}

/**
 * The SDK's `zipalign` and `apksigner` (build-tools), each run in its own process. [java] runs `apksigner.jar`.
 */
class ApkTools(private val zipalign: File, private val apksignerJar: File, private val java: File = currentJava()) {

    /** 4-byte alignment for stored entries, 16 KiB pages for the native libraries (Android 15+ devices). */
    fun align(input: File, output: File) =
        run(listOf(zipalign.path, "-P", "16", "-f", "4", input.path, output.path), emptyMap(), "zipalign")

    /** Signs [input] into [output] with v2 and v3 signatures; minSdk 36 needs no v1 (JAR) signature. */
    fun sign(input: File, output: File, signing: ApkSigning) {
        if (!signing.keystore.isFile) throw IOException("no keystore at ${signing.keystore.path}")
        run(signCommand(input, output, signing), signEnvironment(signing), "apksigner")
    }

    fun signCommand(input: File, output: File, signing: ApkSigning): List<String> = listOf(
        java.path, "-jar", apksignerJar.path, "sign",
        "--ks", signing.keystore.path,
        "--ks-key-alias", signing.alias,
        "--ks-pass", "env:$STORE_PASSWORD_ENV",
        "--key-pass", "env:$KEY_PASSWORD_ENV",
        "--min-sdk-version", ScriptDexer.MIN_API.toString(),
        "--v1-signing-enabled", "false",
        // No .idsig file beside the APK (v4 is for incremental adb installs)
        "--v4-signing-enabled", "false",
        "--out", output.path,
        input.path,
    )

    fun signEnvironment(signing: ApkSigning): Map<String, String> =
        mapOf(STORE_PASSWORD_ENV to String(signing.storePassword), KEY_PASSWORD_ENV to String(signing.keyPassword))

    private fun run(command: List<String>, environment: Map<String, String>, tool: String) {
        val log = Files.createTempFile("skate-$tool", ".log").toFile()
        try {
            val builder = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log)
            builder.environment().putAll(environment)
            val process = builder.start()
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw IOException("$tool did not finish within $TIMEOUT_SECONDS s")
            }
            if (process.exitValue() != 0) throw IOException("$tool failed (exit ${process.exitValue()}): ${log.readText().trim()}")
        } finally {
            log.delete()
        }
    }

    companion object {
        const val STORE_PASSWORD_ENV = "SKATE_APK_STORE_PASSWORD"
        const val KEY_PASSWORD_ENV = "SKATE_APK_KEY_PASSWORD"
        private const val TIMEOUT_SECONDS = 300L
        private const val APKSIGNER_JAR = "lib/apksigner.jar"

        /** The newest stable build-tools holding both tools; null when the SDK has none. */
        fun fromSdk(sdk: File): ApkTools? {
            val zipalignName = if (isWindows()) "zipalign.exe" else "zipalign"
            val zipalign = D8.newest(File(sdk, "build-tools")) { dir ->
                if (File(dir, APKSIGNER_JAR).isFile) File(dir, zipalignName) else File(dir, APKSIGNER_JAR)
            } ?: return null
            return ApkTools(zipalign, File(zipalign.parentFile, APKSIGNER_JAR))
        }

        private fun currentJava(): File =
            File(System.getProperty("java.home"), if (isWindows()) "bin/java.exe" else "bin/java")

        private fun isWindows() = System.getProperty("os.name").orEmpty().startsWith("Windows")
    }
}
