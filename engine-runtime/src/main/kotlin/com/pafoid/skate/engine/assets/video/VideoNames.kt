package com.pafoid.skate.engine.assets.video

import java.text.Normalizer
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * [gameName] as the name of one folder, valid on every platform: characters a file system forbids become spaces, and
 * the result is never empty, `.`, `..` or a Windows device name such as `CON`.
 */
fun gameFolderName(gameName: String): String {
    val visible = buildString {
        gameName.codePoints().forEach { if (isAllowed(it)) appendCodePoint(it) else append(' ') }
    }
    val name = visible.replace(SPACES, " ").trim(' ', '.').take(MAX_FOLDER_LENGTH)
        .dropLastWhile { it.isHighSurrogate() || it == ' ' || it == '.' }
    return when {
        name.isEmpty() -> UNNAMED_GAME
        WINDOWS_DEVICE.matches(name.substringBefore('.').trimEnd()) -> "_$name"
        else -> name
    }
}

/** `<game>_<scene>_<date>_<time>.<extension>` in lower-case ASCII; names sort by time within a scene. */
fun videoFileName(gameName: String, scene: String, extension: String, time: LocalDateTime): String {
    require(VIDEO_EXTENSION.matches(extension)) { "Invalid video file extension '$extension'" }
    val parts = listOf(gameSlug(gameName), slug(scene), TIMESTAMP.format(time)).filter { it.isNotEmpty() }
    return parts.joinToString("_") + ".$extension"
}

internal fun numberedNames(fileName: String): Sequence<String> =
    generateSequence(1) { it + 1 }.map {
        if (it == 1) fileName else "${fileName.substringBeforeLast('.')}-$it.${fileName.substringAfterLast('.')}"
    }

internal fun videoNamePattern(gameName: String): Regex =
    Regex("${Regex.escape(gameSlug(gameName))}(_[a-z0-9-]+)?_$TIMESTAMP_PATTERN(-\\d+)?\\.[a-z0-9]+")

private fun gameSlug(gameName: String) = slug(gameName).ifEmpty { "game" }

private fun slug(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase()
        .replace(NOT_SLUG, "-").take(MAX_SLUG_LENGTH).trim('-')

private fun isAllowed(codePoint: Int): Boolean =
    codePoint !in FORBIDDEN && when (Character.getType(codePoint).toByte()) {
        Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.UNASSIGNED,
        Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
        -> false
        else -> true
    }

internal val VIDEO_EXTENSION = Regex("[a-z0-9]{1,8}")

private const val UNNAMED_GAME = "Game"
private const val MAX_FOLDER_LENGTH = 64
private const val MAX_SLUG_LENGTH = 40
private val FORBIDDEN = "<>:\"/\\|?*".map { it.code }.toSet()
private val SPACES = Regex("\\s+")
private val ACCENTS = Regex("\\p{M}+")
private val NOT_SLUG = Regex("[^a-z0-9]+")
private val WINDOWS_DEVICE = Regex("CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(COM|LPT)[0-9¹²³]", RegexOption.IGNORE_CASE)
private const val TIMESTAMP_PATTERN = "\\d{4}-\\d\\d-\\d\\d_\\d\\d-\\d\\d-\\d\\d"
private val TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)
