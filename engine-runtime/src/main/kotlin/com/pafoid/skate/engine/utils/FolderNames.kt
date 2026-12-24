package com.pafoid.skate.engine.utils

/**
 * True when Windows can create a folder called [name] as it is. A final dot is allowed, although Windows drops it: the
 * folder of `Monsters Inc.` is `Monsters Inc`.
 */
fun isValidFolderName(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." && name.length <= MAX_NAME_LENGTH && !name.endsWith(' ') &&
        name.none { it < ' ' || it in FORBIDDEN_NAME_CHARACTERS } && !isWindowsDeviceName(name)

internal fun isWindowsDeviceName(name: String): Boolean = WINDOWS_DEVICE.matches(name.substringBefore('.').trimEnd())

internal const val FORBIDDEN_NAME_CHARACTERS = "<>:\"/\\|?*"

private const val MAX_NAME_LENGTH = 255
private val WINDOWS_DEVICE = Regex("CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|(COM|LPT)[0-9¹²³]", RegexOption.IGNORE_CASE)
