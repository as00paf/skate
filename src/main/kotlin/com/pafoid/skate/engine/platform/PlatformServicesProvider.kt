package com.pafoid.skate.engine.platform

import java.util.ServiceConfigurationError
import java.util.ServiceLoader

/**
 * A platform backend (Steam on desktop) registered as a `java.util.ServiceLoader` service. The runtime never names a
 * backend: [PlatformServicesFactory] asks the first registered provider, and without one it uses
 * [NoOpPlatformServices].
 */
interface PlatformServicesProvider {
    /** Starts the platform; null when it is not running. May throw when its natives are missing. */
    fun create(): PlatformServices?
}

object PlatformServicesProviders {
    /** The first registered provider, chosen once; null when none is registered or the registration is broken. */
    val default: PlatformServicesProvider? by lazy { find(PlatformServicesProviders::class.java.classLoader) }

    internal fun find(loader: ClassLoader?): PlatformServicesProvider? =
        try {
            ServiceLoader.load(PlatformServicesProvider::class.java, loader).firstOrNull()
        } catch (e: ServiceConfigurationError) {
            null
        } catch (e: LinkageError) { // a provider class that fails to link
            null
        }
}
