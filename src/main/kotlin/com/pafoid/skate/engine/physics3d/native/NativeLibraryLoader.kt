package com.pafoid.skate.engine.physics3d.native

import electrostatic4j.snaploader.platform.util.PlatformPredicate
import java.io.File

/** [name] has no `lib` prefix or extension; [platforms] are the jar folders holding the binary per platform. */
class NativeLibrarySpec(val name: String, val platforms: List<Pair<String, PlatformPredicate>>) {
    companion object {
        val BULLET = NativeLibrarySpec(
            "bulletjme",
            listOf(
                "native/linux/arm64" to PlatformPredicate.LINUX_ARM_64,
                "native/linux/arm32" to PlatformPredicate.LINUX_ARM_32,
                "native/linux/x86_64" to PlatformPredicate.LINUX_X86_64,
                "native/osx/arm64" to PlatformPredicate.MACOS_ARM_64,
                "native/osx/x86_64" to PlatformPredicate.MACOS_X86_64,
                "native/windows/x86_64" to PlatformPredicate.WIN_X86_64,
            ),
        )

        /** One row per `jolt-jni-<OS>` jar. The Linux ARM64 row waits for a jar no build adds yet. */
        val JOLT = NativeLibrarySpec(
            "joltjni",
            listOf(
                "linux/aarch64/com/github/stephengold" to PlatformPredicate.LINUX_ARM_64,
                "linux/x86-64/com/github/stephengold" to PlatformPredicate.LINUX_X86_64,
                "osx/aarch64/com/github/stephengold" to PlatformPredicate.MACOS_ARM_64,
                "osx/x86-64/com/github/stephengold" to PlatformPredicate.MACOS_X86_64,
                "windows/x86-64/com/github/stephengold" to PlatformPredicate.WIN_X86_64,
            ),
        )
    }
}

/**
 * Extracts and loads [spec]'s library once per process, into a content-hashed folder so concurrent processes share it.
 * A refused load is retried after each of [retryDelaysMs]: Windows Smart App Control can block an unsigned DLL
 * (jolt-jni's) until its cloud reputation answer arrives. On Android nothing is extracted: the APK carries the library
 * and [systemLibraryLoader] loads it by name.
 */
class NativeLibraryLoader(
    private val nativeLibraryLoaderService: INativeLibraryLoaderService = DefaultNativeLibraryLoaderService(),
    private val spec: NativeLibrarySpec = NativeLibrarySpec.BULLET,
    private val isCurrentPlatform: (PlatformPredicate) -> Boolean = { it.evaluatePredicate() },
    private val root: () -> File = ::nativesDir,
    private val retryDelaysMs: List<Long> = DEFAULT_RETRY_DELAYS_MS,
    private val systemLibraryLoader: ((String) -> Unit)? = if (isAndroidRuntime()) System::loadLibrary else null,
    private val sleep: (Long) -> Unit = Thread::sleep,
) {
    companion object {
        private val loaded = HashSet<String>()

        /** Why the last load of each library failed, by [NativeLibrarySpec.name]; cleared when it loads. */
        private val failures = HashMap<String, String>()

        /** About 3 s in all: long enough for a late reputation answer, short enough for a start-up fallback. */
        val DEFAULT_RETRY_DELAYS_MS = listOf(100L, 250L, 500L, 1_000L, 1_500L)

        internal fun resetForTests() = synchronized(loaded) {
            loaded.clear()
            failures.clear()
        }

        /** Why library [name] last failed to load in this process, or null (never tried, or loaded). */
        fun failureOf(name: String): String? = synchronized(loaded) { failures[name] }

        /** True on Android's runtime (ART reports `java.vm.name` Dalvik, `java.vendor` The Android Project). */
        fun isAndroidRuntime(
            vmName: String? = System.getProperty("java.vm.name"),
            vendor: String? = System.getProperty("java.vendor"),
        ): Boolean = vmName == "Dalvik" || vendor.orEmpty().contains("Android", ignoreCase = true)

        /** Overrides [nativesDir] (CI, tests); the per-user folder is used when unset. */
        const val NATIVES_DIR_PROPERTY = "skate.natives.dir"

        /** Per-user data directory for physics natives, created if missing. */
        fun nativesDir(): File {
            val dir = System.getProperty(NATIVES_DIR_PROPERTY)?.takeIf { it.isNotBlank() }?.let(::File) ?: nativesDirFor(
                System.getProperty("os.name").orEmpty(),
                System.getProperty("user.home").orEmpty(),
                System.getenv("APPDATA"),
                System.getenv("XDG_CONFIG_HOME"),
            )
            dir.mkdirs()
            return dir
        }

        /** `os.name` is e.g. "Windows 11" or "Mac OS X", so it is compared case-insensitively. */
        internal fun nativesDirFor(osName: String, home: String, appData: String?, xdgConfigHome: String?): File {
            val os = osName.lowercase()
            return when {
                os.startsWith("windows") -> File(appData ?: File(home, "AppData/Roaming").path, "Skate/natives")
                os.startsWith("mac") -> File(home, "Library/Application Support/Skate/natives")
                else -> File(xdgConfigHome ?: File(home, ".config").path, "skate/natives")
            }
        }
    }

    fun loadNativeLibrary(): Boolean = synchronized(loaded) {
        if (spec.name in loaded) return true
        try {
            val byName = systemLibraryLoader
            if (byName != null) byName(spec.name) else loadWithRetries(install())
            loaded += spec.name
            failures -= spec.name
            true
        } catch (e: Throwable) {
            // Missing natives (unsupported platform, stripped export) must not crash the app: callers fall back
            val reason = "${e::class.simpleName}: ${e.message}"
            failures[spec.name] = reason
            System.err.println("Warning: Could not load native physics library ${spec.name}: $reason")
            false
        }
    }

    /** Loads [file], retrying a refused load ([UnsatisfiedLinkError]) after each of [retryDelaysMs]. */
    private fun loadWithRetries(file: File) {
        for (delay in retryDelaysMs) {
            try {
                nativeLibraryLoaderService.load(file)
                return
            } catch (e: UnsatisfiedLinkError) {
                System.err.println("Warning: ${spec.name} load refused (${e.message}); retrying in $delay ms")
                sleep(delay)
            }
        }
        nativeLibraryLoaderService.load(file)
    }

    /** Extracts this platform's bundled binary (or reuses an identical copy) and returns the file to load. */
    internal fun install(): File {
        val folder = spec.platforms.firstOrNull { isCurrentPlatform(it.second) }?.first
            ?: error("no ${spec.name} native for this platform")
        val fileName = System.mapLibraryName(spec.name)
        val bytes = nativeLibraryLoaderService.openResource("$folder/$fileName")?.use { it.readBytes() }
            ?: error("$folder/$fileName is not on the classpath")
        return NativeExtractor.install(root(), spec.name, fileName, bytes)
    }
}
