package com.pafoid.skate.android.scripts

import com.pafoid.skate.engine.scripting.api.SkateScript
import com.pafoid.skate.engine.scripting.host.PrecompiledKotlinScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptLoader
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer

object DexScriptLoader : ScriptLoader {
    override val extension = "dex"

    override fun loadClass(artifact: ByteArray, className: String): Class<*> =
        InMemoryDexClassLoader(ByteBuffer.wrap(artifact), SkateScript::class.java.classLoader).loadClass(className)

    fun host(readPack: (String) -> ByteArray?, readAsset: (String) -> ByteArray?) =
        PrecompiledKotlinScriptHost(readBytes = { path -> readPack(path) ?: readAsset(path) }, loader = this)
}
