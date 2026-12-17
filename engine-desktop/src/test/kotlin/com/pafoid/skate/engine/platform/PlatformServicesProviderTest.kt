package com.pafoid.skate.engine.platform

import java.net.URL
import java.nio.file.Files
import java.util.Collections
import java.util.Enumeration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

class PlatformServicesProviderTest {

    @Test
    fun find_DesktopRegistersSteam() {
        // Instantiating the provider does not start Steam: only create() does.
        assertIs<SteamPlatformServicesProvider>(PlatformServicesProviders.find(PlatformServicesProviderTest::class.java.classLoader))
    }

    @Test
    fun find_NoRegisteredProvider_IsNull() {
        assertNull(PlatformServicesProviders.find(object : ClassLoader(null) {}))
    }

    @Test
    fun find_RegistrationNamesAMissingClass_IsNull() {
        val services = Files.createTempFile("platform-provider", ".txt")
        try {
            Files.writeString(services, "com.example.MissingPlatformServicesProvider\n")
            val broken = object : ClassLoader(null) {
                override fun findResources(name: String): Enumeration<URL> =
                    if (name == "META-INF/services/${PlatformServicesProvider::class.java.name}") {
                        Collections.enumeration(listOf(services.toUri().toURL()))
                    } else {
                        Collections.emptyEnumeration()
                    }
            }
            assertNull(PlatformServicesProviders.find(broken))
        } finally {
            Files.deleteIfExists(services)
        }
    }

    @Test
    fun factory_NoProviderOnThisPlatform_FallsBackWithoutWritingTheAppIdFile() {
        val reasons = ArrayList<String>()
        val services = PlatformServicesFactory.create(
            SteamSettings(enabled = true, appId = 480),
            steamEnabled = true,
            steam = null,
            writeAppIdFile = { error("must not be called") },
            onFallback = { reasons += it },
        )
        assertFalse(services.isPlatformAvailable)
        assertEquals(listOf("Steam not supported on this platform"), reasons)
    }
}
