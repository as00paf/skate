package com.pafoid.skate.android.game

import com.pafoid.skate.android.scripts.DexModuleLoader
import com.pafoid.skate.engine.assets.pack.PackedGameModule
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.scripting.host.ScriptError
import com.pafoid.skate.engine.scripting.modules.ModuleLoader
import com.pafoid.skate.engine.scripting.modules.ProjectModuleHost
import com.pafoid.skate.engine.utils.ModuleCompileException
import java.io.File

object PlayerModule {
    fun artifactPath(loader: ModuleLoader): String = "${PackedGameModule.DIR}/module.${loader.extension}"

    fun register(
        projectName: String,
        readPack: (String) -> ByteArray?,
        readAsset: (String) -> ByteArray?,
        serializer: Serializer,
        logger: LoggerService,
        loader: ModuleLoader = DexModuleLoader,
    ): ProjectModuleHost? {
        val info = try {
            readPack(PackedGameModule.INFO_PATH)?.let(PackedGameModule::decode) ?: return null
        } catch (e: Exception) {
            logger.logError("Could not read the game module from the pack", e, source = "game")
            return null
        }
        val path = artifactPath(loader)
        val artifact = readAsset(path) ?: readPack(path)
        if (artifact == null) {
            logger.logGame("Game module ${info.entry}: $path is missing; export the game again", LoggerService.LogLevel.ERROR)
            return null
        }
        val host = ProjectModuleHost(File(projectName), serializer, onError = { logger.logGame(describe(it), LoggerService.LogLevel.ERROR) }, loader = loader)
        return when (val result = host.apply(artifact, info.entry, info.key, emptyList())) {
            is ProjectModuleHost.LoadResult.Loaded -> host.also { logger.log("Game module ${result.entry} registered", source = "game", outputToConsole = true) }
            else -> null
        }
    }

    private fun describe(error: ScriptError): String = "Game module: " + ModuleCompileException.describe(error)
}
