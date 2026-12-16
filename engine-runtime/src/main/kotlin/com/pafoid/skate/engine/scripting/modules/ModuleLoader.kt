package com.pafoid.skate.engine.scripting.modules

import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.scripting.host.JarBytesClassLoader

/**
 * The seam between a compiled module's bytes and its class loader, as `ScriptLoader` is for scripts. [JvmModuleLoader]
 * reads the jar `ProjectCodeCompiler` writes; Android supplies a dex loader (`InMemoryDexClassLoader`).
 */
interface ModuleLoader {
    val extension: String

    /** A new class loader over [artifact]; engine classes resolve through the engine's own loader. */
    fun load(artifact: ByteArray): ClassLoader
}

object JvmModuleLoader : ModuleLoader {
    override val extension = "jar"

    override fun load(artifact: ByteArray): ClassLoader = JarBytesClassLoader(artifact, GameModule::class.java.classLoader)
}

/** The module's entry point: a Kotlin `object` (its `INSTANCE`) or a class with a no-argument constructor. */
internal fun instantiateModule(loader: ClassLoader, entry: String): GameModule {
    val type = Class.forName(entry, true, loader)
    val instance = runCatching { type.getField("INSTANCE").get(null) }.getOrNull()
        ?: type.getDeclaredConstructor().also { it.isAccessible = true }.newInstance()
    return instance as? GameModule ?: error("$entry does not implement GameModule")
}

/** True when [loader] itself defined [className] (not its parent). */
internal fun definedBy(loader: ClassLoader, className: String): Boolean =
    if (loader is JarBytesClassLoader) className in loader.classNames
    else runCatching { Class.forName(className, false, loader).classLoader === loader }.getOrDefault(false)
