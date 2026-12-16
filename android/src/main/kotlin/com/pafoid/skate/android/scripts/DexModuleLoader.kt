package com.pafoid.skate.android.scripts

import com.pafoid.skate.engine.modules.GameModule
import com.pafoid.skate.engine.scripting.modules.ModuleLoader
import dalvik.system.InMemoryDexClassLoader
import java.nio.ByteBuffer

/**
 * Loads the game module (the project's `Code/`) from the dex the export made of its jar (`ScriptDexer`,
 * `skate/code/module.dex`), in memory, as [DexScriptLoader] loads scripts. Engine classes resolve through the app's
 * loader.
 */
object DexModuleLoader : ModuleLoader {
    override val extension = "dex"

    override fun load(artifact: ByteArray): ClassLoader =
        InMemoryDexClassLoader(ByteBuffer.wrap(artifact), GameModule::class.java.classLoader)
}
