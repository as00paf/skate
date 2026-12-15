package com.pafoid.skate.engine.launcher

import com.pafoid.skate.engine.assets.pack.PackBuilder
import com.pafoid.skate.engine.assets.pack.PackSource
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.fileExtension
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.utils.Atlas
import com.pafoid.skate.engine.utils.ModuleCompileException
import java.io.File

/**
 * The project's `Code/` module in an exported game: [register] loads it from the pack before the first
 * scene, so the scenes' module components deserialize; the caller then calls [ProjectModuleHost.startPlay] once the
 * engine runs. A module that fails to load is logged and the game runs without it (its components stay missing).
 */
object GameModuleStartup {
    /** Null when the pack has no module or it cannot load. */
    fun register(projectName: String, readBytes: (String) -> ByteArray?, serializer: Serializer, logger: LoggerService): ProjectModuleHost? {
        val packed = try {
            PackedGameModule.read(readBytes) ?: return null
        } catch (e: Exception) {
            logger.logError("Could not read the game module from the pack", e, source = "game")
            return null
        }
        val host = ProjectModuleHost(File(projectName), serializer, onError = { logger.logGame(describe(it), LoggerService.LogLevel.ERROR) })
        return when (val result = host.apply(packed.jar, packed.info.entry, packed.info.key, emptyList())) {
            is ProjectModuleHost.LoadResult.Loaded -> host.also { logger.logGame("Game module ${result.entry} registered") }
            else -> null
        }
    }

    /** Reads [path] from a pack whose entries start at [offset]; null when the pack has no such entry. */
    fun reader(pack: PackSource, atlas: Atlas, offset: Int): (String) -> ByteArray? = { path ->
        atlas[path.fileExtension()]?.firstOrNull { it.path == path }?.let { info ->
            PackBuilder.unpack(pack.read(info.position.toLong() + offset, info.size), info.compressed)
        }
    }

    fun describe(error: ScriptError): String = "Game module: " + ModuleCompileException.describe(error)
}
