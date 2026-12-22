package com.pafoid.skate.android.scripts

import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.scripting.modules.ModuleLoader
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer

object DexModuleLoader : ModuleLoader {
    override val extension = "dex"

    override fun load(artifact: ByteArray): ClassLoader =
        InMemoryDexClassLoader(ByteBuffer.wrap(artifact), GameModule::class.java.classLoader)
}
