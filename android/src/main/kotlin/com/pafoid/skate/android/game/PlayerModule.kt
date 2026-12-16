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

/**
 * The project's `Code/` module in the Android player, as the desktop's `GameModuleStartup` loads it:
 * [register] before the first scene, so the scenes' module components deserialize, then the caller runs
 * [ProjectModuleHost.startPlay] once the engine runs and [ProjectModuleHost.close] when the game ends.
 *
 * The pack names the module (`skate/code/module.json`); its classes come from `skate/code/module.<extension>` of the
 * [loader]: the dex the export wrote as an APK asset ([DexModuleLoader]), or the pack's jar for a JVM loader. A
 * module that cannot load is logged and the game runs without it (its components stay missing).
 */
object PlayerModule {
    /** The module's artifact path for [loader]: `skate/code/module.dex` on Android. */
    fun artifactPath(loader: ModuleLoader): String = "${PackedGameModule.DIR}/module.${loader.extension}"

    /** Null when the pack has no module or it cannot load. [readPack] reads pack paths, [readAsset] APK assets. */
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
            // To logcat as well: the one sign on a phone that the game's code loaded
            is ProjectModuleHost.LoadResult.Loaded -> host.also { logger.log("Game module ${result.entry} registered", source = "game", outputToConsole = true) }
            else -> null
        }
    }

    private fun describe(error: ScriptError): String = "Game module: " + ModuleCompileException.describe(error)
}
