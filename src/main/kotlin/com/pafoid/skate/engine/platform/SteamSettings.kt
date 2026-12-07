package com.pafoid.skate.engine.platform

import kotlinx.serialization.Serializable

/** Why [SteamSettings] cannot start Steam, or which achievement entries are wrong. The editor translates each. */
enum class SteamSettingsIssue { APP_ID_INVALID, ACHIEVEMENT_ID_INVALID, ACHIEVEMENT_ID_DUPLICATE }

/**
 * One achievement the game unlocks (NET-11): [id] is its API name in Steamworks (letters, digits and `_`), the name
 * game code passes to [Achievements.unlock]. [note] is a free description for the team; Steam shows its own text.
 */
@Serializable
data class SteamAchievement(val id: String = "", val note: String = "")

/**
 * The project's Steam setup (NET-11), saved in the project and edited in Project Settings > Steam.
 *
 * - [enabled] and [appId]: Steam starts only when both are set; otherwise the game runs on [NoOpPlatformServices].
 *   During development Steam also needs `steam_appid.txt` (written by [SteamAppIdFile]); a game launched by Steam
 *   gets its app ID from the client.
 * - [achievements]: the API names the game unlocks, so they are checked in one place.
 * - Networking (Steam lobbies and peer-to-peer) follows Project Settings > Network > Transport (NET-10).
 *
 * The upload target (`SteamPublishTarget`, NET-07) keeps its own app ID: a game may upload to a different app
 * (a playtest app, for example) than the one it runs as.
 */
@Serializable
data class SteamSettings(
    val enabled: Boolean = false,
    val appId: Long = 0,
    val achievements: List<SteamAchievement> = emptyList(),
) {
    /** Problems in a stable order; empty when the settings are usable. An unused, disabled setup has no issues. */
    fun issues(): List<SteamSettingsIssue> = buildList {
        if (enabled && !isValidSteamAppId(appId)) add(SteamSettingsIssue.APP_ID_INVALID)
        if (achievements.any { !isValidAchievementId(it.id) }) add(SteamSettingsIssue.ACHIEVEMENT_ID_INVALID)
        val ids = achievements.map { it.id }.filter { it.isNotEmpty() }
        if (ids.size != ids.toSet().size) add(SteamSettingsIssue.ACHIEVEMENT_ID_DUPLICATE)
    }

    /** True when the game should try to start Steam. */
    val startsSteam: Boolean get() = enabled && isValidSteamAppId(appId)

    fun hasAchievement(id: String): Boolean = achievements.any { it.id == id }
}

/** Steam app IDs are positive 32-bit numbers. */
fun isValidSteamAppId(appId: Long): Boolean = appId in 1..UInt.MAX_VALUE.toLong()

private val ACHIEVEMENT_ID = Regex("[A-Za-z0-9_]{1,128}")

fun isValidAchievementId(id: String): Boolean = ACHIEVEMENT_ID.matches(id)

/** A free achievement ID that [isValidAchievementId] accepts: `ACHIEVEMENT_1`, `ACHIEVEMENT_2`, ... */
fun SteamSettings.nextAchievementId(): String =
    generateSequence(1) { it + 1 }.map { "ACHIEVEMENT_$it" }.first { !hasAchievement(it) }

/** [text] as the app ID: digits only, blank or unreadable gives 0 (not set). Out-of-range values stay so [SteamSettings.issues] reports them. */
fun SteamSettings.withAppId(text: String): SteamSettings = copy(appId = text.trim().toLongOrNull()?.coerceAtLeast(0) ?: 0)

/** Adds an achievement with a free ID (see [nextAchievementId]). */
fun SteamSettings.withAchievementAdded(): SteamSettings = copy(achievements = achievements + SteamAchievement(nextAchievementId()))

/** Replaces entry [index]; the ID is trimmed. Out-of-range indexes change nothing. */
fun SteamSettings.withAchievement(index: Int, id: String, note: String): SteamSettings {
    if (index !in achievements.indices) return this
    return copy(achievements = achievements.toMutableList().also { it[index] = SteamAchievement(id.trim(), note) })
}

fun SteamSettings.withoutAchievement(index: Int): SteamSettings =
    if (index !in achievements.indices) this else copy(achievements = achievements.filterIndexed { i, _ -> i != index })

/** The open project's [SteamSettings]; set by the editor when a project opens and on each edit. */
object PlatformSettings {
    @Volatile
    var steam: SteamSettings = SteamSettings()
}

/**
 * `steam_appid.txt` for development runs: Steamworks reads it from the working directory when the game was not
 * launched by the Steam client. [ensure] writes it only when missing or different, and never for an invalid ID.
 */
object SteamAppIdFile {
    const val NAME = "steam_appid.txt"

    /** Returns true when [dir] now holds a file with [appId]. */
    fun ensure(dir: java.io.File, appId: Long): Boolean {
        if (!isValidSteamAppId(appId)) return false
        val file = java.io.File(dir, NAME)
        val text = appId.toString()
        if (file.isFile && runCatching { file.readText().trim() }.getOrNull() == text) return true
        return runCatching { file.writeText(text) }.isSuccess
    }

    /**
     * [ensure], or the warning to log when [dir] cannot hold the file (NET-14: a read-only working folder). Steam
     * still gets a chance to start then: a game launched by the Steam client does not need the file.
     */
    fun ensureOrWarning(dir: java.io.File, appId: Long): String? =
        if (ensure(dir, appId)) null
        else "Steam: could not write $NAME with app ID $appId to ${dir.absolutePath} (read-only?). Outside the Steam " +
            "client Steam then cannot start; run from a writable folder, or create that file with the app ID in it."
}
