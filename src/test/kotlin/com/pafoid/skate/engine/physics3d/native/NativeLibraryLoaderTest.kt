package com.pafoid.skate.engine.physics3d.native

import electrostatic4j.snaploader.platform.util.PlatformPredicate
import io.mockk.*
import org.junit.jupiter.api.*
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File

class NativeLibraryLoaderTest {

    @TempDir
    lateinit var root: File

    private lateinit var service: INativeLibraryLoaderService
    private val loadedFiles = mutableListOf<File>()
    private val binary = "fake native".toByteArray()

    /** Pretends this machine is Windows x64, so the spec's Windows row is used on any test host. */
    private val onWindows: (PlatformPredicate) -> Boolean = { it === PlatformPredicate.WIN_X86_64 }

    private val sleeps = mutableListOf<Long>()

    private fun loader(spec: NativeLibrarySpec = NativeLibrarySpec.BULLET, retries: List<Long> = emptyList()) =
        NativeLibraryLoader(service, spec, onWindows, { root }, retries, systemLibraryLoader = null) { sleeps += it }

    @BeforeEach
    fun setup() {
        NativeLibraryLoader.resetForTests()
        service = mockk()
        every { service.openResource(any()) } answers { ByteArrayInputStream(binary) }
        every { service.load(capture(loadedFiles)) } just Runs
    }

    @AfterEach
    fun teardown() {
        NativeLibraryLoader.resetForTests()
    }

    @Test
    fun NativeLoader_FirstCall_ExtractsTheWindowsBinaryAndLoadsIt() {
        Assertions.assertTrue(loader().loadNativeLibrary())

        verify(exactly = 1) { service.openResource("native/windows/x86_64/${System.mapLibraryName("bulletjme")}") }
        Assertions.assertEquals(1, loadedFiles.size)
        Assertions.assertArrayEquals(binary, loadedFiles.single().readBytes())
    }

    @Test
    fun NativeLoader_CalledTwice_LoadsOnce() {
        Assertions.assertTrue(loader().loadNativeLibrary())
        Assertions.assertTrue(loader().loadNativeLibrary())

        verify(exactly = 1) { service.load(any()) }
    }

    @Test
    fun NativeLoader_SpecsLoadIndependently() {
        loader().loadNativeLibrary()
        loader(NativeLibrarySpec.JOLT).loadNativeLibrary()

        // One load per library: Bullet's flag does not stop Jolt from loading
        verify(exactly = 2) { service.load(any()) }
        verify { service.openResource("windows/x86-64/com/github/stephengold/${System.mapLibraryName("joltjni")}") }
    }

    @Test
    fun NativeLoader_InstallsIntoAVersionedSubfolderOfTheRoot() {
        loader().loadNativeLibrary()

        val file = loadedFiles.single()
        Assertions.assertEquals(NativeExtractor.versionDir(root, "bulletjme", binary), file.parentFile)
        Assertions.assertEquals(root, file.parentFile.parentFile)
        Assertions.assertTrue(file.parentFile.name.matches(Regex("bulletjme-[0-9a-f]{16}")), file.parentFile.name)
    }

    @Test
    fun NativeLoader_SecondProcess_ReusesTheInstalledFile() {
        loader().loadNativeLibrary()
        val first = loadedFiles.single()
        val stamp = first.lastModified() - 10_000
        first.setLastModified(stamp)

        // A new process: the in-memory flag is gone, the folder is not
        NativeLibraryLoader.resetForTests()
        loader().loadNativeLibrary()

        Assertions.assertEquals(first, loadedFiles.last())
        Assertions.assertEquals(stamp, first.lastModified(), "an identical installed DLL must not be rewritten")
    }

    @Test
    fun NativeLoader_NoBinaryForThisPlatform_ReturnsFalse() {
        val noPlatform = NativeLibraryLoader(service, NativeLibrarySpec.BULLET, { false }, root = { root }, systemLibraryLoader = null)

        Assertions.assertFalse(noPlatform.loadNativeLibrary())
        verify(exactly = 0) { service.load(any()) }
    }

    @Test
    fun NativeLoader_ResourceMissing_ReturnsFalse() {
        every { service.openResource(any()) } returns null

        Assertions.assertFalse(loader().loadNativeLibrary())
        verify(exactly = 0) { service.load(any()) }
    }

    @Test
    fun NativeLoader_Failure_ReturnsFalseAndRetriesNextTime() {
        every { service.load(any()) } throws UnsatisfiedLinkError("missing")

        Assertions.assertFalse(loader().loadNativeLibrary())
        Assertions.assertFalse(loader().loadNativeLibrary())
        verify(exactly = 2) { service.load(any()) }
    }

    @Test
    fun NativeLoader_LoadBlockedThenAllowed_RetriesAndLoads() {
        // PHY-42: Smart App Control refuses a new unsigned DLL until its reputation check answers, then allows it
        var refusals = 2
        every { service.load(capture(loadedFiles)) } answers {
            if (refusals-- > 0) throw UnsatisfiedLinkError("joltjni.dll: An Application Control policy has blocked this file")
        }

        Assertions.assertTrue(loader(NativeLibrarySpec.JOLT, retries = listOf(10L, 20L, 30L)).loadNativeLibrary())

        Assertions.assertEquals(3, loadedFiles.size, "two refused loads, then the one that worked")
        Assertions.assertEquals(listOf(10L, 20L), sleeps)
        Assertions.assertNull(NativeLibraryLoader.failureOf("joltjni"))
    }

    @Test
    fun NativeLoader_LoadAlwaysBlocked_GivesUpAfterTheRetriesAndKeepsTheReason() {
        every { service.load(any()) } throws UnsatisfiedLinkError("An Application Control policy has blocked this file")

        Assertions.assertFalse(loader(NativeLibrarySpec.JOLT, retries = listOf(10L, 20L)).loadNativeLibrary())

        verify(exactly = 3) { service.load(any()) }
        Assertions.assertEquals(listOf(10L, 20L), sleeps)
        val reason = NativeLibraryLoader.failureOf("joltjni")
        Assertions.assertTrue(reason!!.contains("Application Control policy has blocked this file"), reason)
    }

    @Test
    fun NativeLoader_ExtractionFails_NoRetry() {
        every { service.openResource(any()) } returns null

        Assertions.assertFalse(loader(retries = listOf(10L)).loadNativeLibrary())

        Assertions.assertTrue(sleeps.isEmpty(), "only a refused load is worth waiting for")
        Assertions.assertTrue(NativeLibraryLoader.failureOf("bulletjme")!!.contains("not on the classpath"))
    }

    @Test
    fun NativeLoader_DefaultRetries_StayWithinAFewSeconds() {
        Assertions.assertTrue(NativeLibraryLoader.DEFAULT_RETRY_DELAYS_MS.sum() in 1_000L..5_000L)
    }

    @Test
    fun NativeLoader_JoltSpec_UsesTheJoltJniJarFolder() {
        Assertions.assertEquals("joltjni", NativeLibrarySpec.JOLT.name)
        Assertions.assertTrue(NativeLibrarySpec.JOLT.platforms.any { it.first == "windows/x86-64/com/github/stephengold" })
    }

    /**
     * PHY-48: the Jolt natives per OS, as packed in the jolt-jni 6.2.0 `ReleaseSp` jars (`jolt-jni-Linux64`,
     * `-Linux_ARM64`, `-MacOSX64`, `-MacOSX_ARM64`, `-Windows64`): Linux and macOS exports (AST-30) ship Jolt too.
     */
    @Test
    fun NativeLoader_JoltSpec_ListsTheNativesOfEachOs_AndEachMachineLoadsItsOwn() {
        val expected = mapOf(
            PlatformPredicate.LINUX_X86_64 to "linux/x86-64/com/github/stephengold",
            PlatformPredicate.LINUX_ARM_64 to "linux/aarch64/com/github/stephengold",
            PlatformPredicate.MACOS_X86_64 to "osx/x86-64/com/github/stephengold",
            PlatformPredicate.MACOS_ARM_64 to "osx/aarch64/com/github/stephengold",
            PlatformPredicate.WIN_X86_64 to "windows/x86-64/com/github/stephengold",
        )
        Assertions.assertEquals(expected, NativeLibrarySpec.JOLT.platforms.associate { (folder, platform) -> platform to folder })

        for ((platform, folder) in expected) {
            NativeLibraryLoader.resetForTests()
            val loader = NativeLibraryLoader(service, NativeLibrarySpec.JOLT, { it === platform }, { root }, emptyList(), null) {}
            Assertions.assertTrue(loader.loadNativeLibrary(), "$platform")
            verify { service.openResource("$folder/${System.mapLibraryName("joltjni")}") }
        }
    }

    @Test
    fun NativeLoader_OnAndroid_LoadsEachLibraryByNameWithoutExtracting() {
        // AND-1: the APK carries lib<name>.so; nothing is extracted and the desktop loader is never used
        val names = mutableListOf<String>()
        val android = { spec: NativeLibrarySpec ->
            NativeLibraryLoader(service, spec, { false }, { root }, emptyList(), systemLibraryLoader = { names += it })
        }

        Assertions.assertTrue(android(NativeLibrarySpec.BULLET).loadNativeLibrary())
        Assertions.assertTrue(android(NativeLibrarySpec.JOLT).loadNativeLibrary())
        Assertions.assertTrue(android(NativeLibrarySpec.JOLT).loadNativeLibrary())

        Assertions.assertEquals(listOf("bulletjme", "joltjni"), names)
        verify(exactly = 0) { service.openResource(any()) }
        verify(exactly = 0) { service.load(any()) }
        Assertions.assertTrue(root.listFiles().isNullOrEmpty(), "nothing extracted on Android")
    }

    @Test
    fun NativeLoader_OnAndroid_MissingLibrary_ReturnsFalseWithTheReason() {
        val loader = NativeLibraryLoader(service, NativeLibrarySpec.JOLT, { false }, { root }, listOf(10L),
            systemLibraryLoader = { throw UnsatisfiedLinkError("dlopen failed: library \"libjoltjni.so\" not found") })

        Assertions.assertFalse(loader.loadNativeLibrary())
        Assertions.assertTrue(sleeps.isEmpty(), "no Smart App Control retries on Android")
        Assertions.assertTrue(NativeLibraryLoader.failureOf("joltjni")!!.contains("libjoltjni.so"))
    }

    @Test
    fun NativeLoader_DetectsAndroidsRuntime() {
        Assertions.assertTrue(NativeLibraryLoader.isAndroidRuntime("Dalvik", "The Android Project"))
        Assertions.assertTrue(NativeLibraryLoader.isAndroidRuntime(null, "The Android Project"))
        Assertions.assertFalse(NativeLibraryLoader.isAndroidRuntime("OpenJDK 64-Bit Server VM", "Microsoft"))
        Assertions.assertFalse(NativeLibraryLoader.isAndroidRuntime(null, null))
        Assertions.assertFalse(NativeLibraryLoader.isAndroidRuntime(), "the test JVM is a desktop JVM")
    }

    @Test
    fun NativeLoader_DirIsUserHomeBasedNotCwd() {
        // PHY-18: natives must extract to a per-user data folder, not the app's working directory (which can be
        // read-only, e.g. Program Files for an exported game).
        val dir = NativeLibraryLoader.nativesDirFor(
            System.getProperty("os.name").orEmpty(),
            System.getProperty("user.home").orEmpty(),
            System.getenv("APPDATA"),
            System.getenv("XDG_CONFIG_HOME"),
        ).path
        val home = System.getProperty("user.home").orEmpty()
        val appData = System.getenv("APPDATA")
        Assertions.assertTrue(
            dir.startsWith(home) || (appData != null && dir.startsWith(appData)),
            "nativesDir should resolve under user home or APPDATA, got: $dir",
        )
        Assertions.assertFalse(
            dir.startsWith(System.getProperty("user.dir").orEmpty()),
            "nativesDir must NOT be the working directory (read-only risk): $dir",
        )
    }

    @Test
    fun NativeLoader_WindowsOsName_UsesAppDataEvenWhenCapitalised() {
        val dir = NativeLibraryLoader.nativesDirFor("Windows 11", "C:/Users/u", "C:/Users/u/AppData/Roaming", null)
        Assertions.assertEquals(File("C:/Users/u/AppData/Roaming", "Skate/natives"), dir)
    }

    @Test
    fun NativeLoader_MacAndLinux_UsePerUserConfigFolders() {
        Assertions.assertEquals(
            File("/Users/u", "Library/Application Support/Skate/natives"),
            NativeLibraryLoader.nativesDirFor("Mac OS X", "/Users/u", null, null),
        )
        Assertions.assertEquals(
            File("/home/u/.config", "skate/natives"),
            NativeLibraryLoader.nativesDirFor("Linux", "/home/u", null, null),
        )
    }

    @Test
    fun NativeLoader_NativesDir_ExistsSoTheExtractorCanWriteIntoIt() {
        Assertions.assertTrue(NativeLibraryLoader.nativesDir().isDirectory)
    }

    @Test
    fun NativeLoader_NativesDirProperty_OverridesThePerUserFolder() {
        val previous = System.getProperty(NativeLibraryLoader.NATIVES_DIR_PROPERTY)
        try {
            System.setProperty(NativeLibraryLoader.NATIVES_DIR_PROPERTY, File(root, "ci").path)
            Assertions.assertEquals(File(root, "ci"), NativeLibraryLoader.nativesDir())
            Assertions.assertTrue(File(root, "ci").isDirectory)
        } finally {
            if (previous == null) System.clearProperty(NativeLibraryLoader.NATIVES_DIR_PROPERTY)
            else System.setProperty(NativeLibraryLoader.NATIVES_DIR_PROPERTY, previous)
        }
    }
}
