package com.pafoid.skate.android.scripts

import com.pafoid.skate.engine.scripting.api.SkateScript
import com.pafoid.skate.engine.scripting.host.PrecompiledKotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptLoader
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer

/**
 * Loads a precompiled script's class from the dex the export made of its jar (`ScriptDexer`), in memory: no file is
 * written. The script's own loader resolves the engine's classes through the app's.
 */
object DexScriptLoader : ScriptLoader {
    override val extension = "dex"

    override fun loadClass(artifact: ByteArray, className: String): Class<*> =
        InMemoryDexClassLoader(ByteBuffer.wrap(artifact), SkateScript::class.java.classLoader).loadClass(className)

    /**
     * The player's Kotlin host. The index comes from the pack, each script's dex from the APK assets at the same path
     * ([readAsset]); there is no compiler, so a script missing from the index fails with an error naming it.
     */
    fun host(readPack: (String) -> ByteArray?, readAsset: (String) -> ByteArray?) =
        PrecompiledKotlinScriptHost(readBytes = { path -> readPack(path) ?: readAsset(path) }, loader = this)
}
