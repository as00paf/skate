package com.pafoid.skate.engine.assets.save

import com.pafoid.skate.engine.BuildConfig
import com.pafoid.skate.engine.assets.serialization.writeAtomically
import com.pafoid.skate.engine.assets.video.gameFolderName
import com.pafoid.skate.engine.utils.Hashing
import com.pafoid.skate.engine.utils.isValidFolderName
import java.io.File

/** [directory] is a user data folder, never the pack. Writes are atomic. */
class SaveGameStore(val directory: File, private val engineVersion: String = BuildConfig.ENGINE_VERSION) {

    fun save(slot: String, game: SaveGame) = writeAtomically(fileOf(slot), game.encode(engineVersion))

    /** Throws [SaveVersionMismatchException] for another engine's save. */
    fun load(slot: String): SaveGame? = fileOf(slot).takeIf { it.isFile }?.let { SaveGame.decode(it.readBytes(), engineVersion) }

    fun slots(): List<String> =
        directory.listFiles { f -> f.isFile && f.name.endsWith(".$SAVE_EXTENSION") }
            ?.map { it.name.removeSuffix(".$SAVE_EXTENSION") }?.sorted().orEmpty()

    fun delete(slot: String): Boolean = fileOf(slot).delete()

    fun fileOf(slot: String): File {
        require(SLOT_NAME.matches(slot)) { "Invalid save slot name '$slot' (letters, digits, '-', '_')" }
        return File(directory, "$slot.$SAVE_EXTENSION")
    }
}

const val SAVE_EXTENSION = "sksave"

private val SLOT_NAME = Regex("[A-Za-z0-9_-]{1,64}")

/**
 * `%APPDATA%\<game>\Saves` on Windows, else `~/.<game>/saves`. A [gameName] that cannot name a Windows folder gets a
 * readable one that ends in a hash of the name, so two such games never share their saves.
 */
fun defaultSaveDirectory(gameName: String, env: (String) -> String? = System::getenv): File =
    env("APPDATA")?.takeIf { it.isNotBlank() }?.let { File(it, "${windowsFolderName(gameName)}${File.separator}Saves") }
        ?: File(System.getProperty("user.home"), ".$gameName${File.separator}saves")

private fun windowsFolderName(gameName: String): String =
    if (isValidFolderName(gameName)) {
        gameName
    } else {
        "${gameFolderName(gameName)}-${Hashing.sha256(gameName).take(FOLDER_HASH_LENGTH)}"
    }

private const val FOLDER_HASH_LENGTH = 8
