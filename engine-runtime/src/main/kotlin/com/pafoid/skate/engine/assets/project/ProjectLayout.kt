package com.pafoid.skate.engine.assets.project

import java.io.File

enum class AssetFolder(val dirName: String) {
    MODELS("Models"),
    ANIMATIONS("Animations"),
    TEXTURES("Textures"),
    MATERIALS("Materials"),
    SOUNDS("Sounds"),
    SCRIPTS("Scripts"),
    SHADERS("Shaders"),
    FONTS("Fonts"),
    DATA("Data"),
    PREFABS("Prefabs"),
    ITEMS("Items"),
}

/**
 * ```
 * <project>/
 *   <name>.skateproject
 *   Assets/
 *     Models/ Animations/ Textures/ Materials/ Sounds/ Scripts/ Shaders/ Fonts/ Data/ Prefabs/ Items/
 *     strings.properties
 *   Scenes/
 *   Builds/                 export output
 * ```
 */
object ProjectLayout {
    const val ASSETS_DIR = "Assets"
    const val SCENES_DIR = "Scenes"
    const val BUILDS_DIR = "Builds"
    const val STRINGS_FILE = "strings.properties"

    /** A dot folder, so hidden from `AssetRegistry.scan` and from exports. */
    const val HIDDEN_DIR = ".skate"

    /** What one user's editor keeps for the project; Git ignores it. */
    const val USER_DIR = "$HIDDEN_DIR/user"

    fun assetsDir(projectDir: File): File = File(projectDir, ASSETS_DIR)

    fun typeDir(projectDir: File, folder: AssetFolder): File = File(assetsDir(projectDir), folder.dirName)

    fun scenesDir(projectDir: File): File = File(projectDir, SCENES_DIR)

    fun buildsDir(projectDir: File): File = File(projectDir, BUILDS_DIR)

    /** The slots of Play in the editor, apart from the exported game's `defaultSaveDirectory`. */
    fun playSavesDir(projectDir: File): File = File(projectDir, "$USER_DIR/saves")

    /** Its `.gitignore` holds `cache/`: the ledger is committed, staging and backups are not. */
    fun ensureHiddenDir(projectDir: File): File {
        val dir = File(projectDir, HIDDEN_DIR)
        dir.mkdirs()
        val ignore = File(dir, ".gitignore")
        if (!ignore.exists()) ignore.writeText("cache/\n")
        return dir
    }

    fun assetPath(relative: String): String = "$ASSETS_DIR/" + relative.replace('\\', '/').trimStart('/')

    fun create(projectDir: File): File {
        listOf(assetsDir(projectDir), scenesDir(projectDir), buildsDir(projectDir)).forEach { it.mkdirs() }
        AssetFolder.entries.forEach { typeDir(projectDir, it).mkdirs() }
        return assetsDir(projectDir)
    }

    /** Any `assets` folder other than [ASSETS_DIR], and any folder repeating a sibling's name in another case. */
    fun duplicateAssetFolders(projectDir: File): List<File> {
        val root = assetsDir(projectDir).absoluteFile
        val dirs = projectDir.walkTopDown().onEnter { it == projectDir || !it.name.startsWith(".") }
            .filter { it.isDirectory && it != projectDir }.toList()
        val namedAssets = dirs.filter { it.name.equals(ASSETS_DIR, ignoreCase = true) && it.absoluteFile != root }
        val caseTwins = dirs.groupBy { (it.parentFile.absolutePath to it.name.lowercase()) }.values
            .filter { it.size > 1 }.flatten()
        return (namedAssets + caseTwins).distinct()
    }
}
