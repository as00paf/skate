package com.pafoid.skate.engine.render.ui

/**
 * The fonts of the runtime UI and of text in the scene, each baked or read once. GL thread only.
 *
 * @param load The atlas of a font asset, or of the default font for null; throws when it cannot be read.
 * @param create The drawable font of an atlas, which uploads it: only fonts the UI draws with get one.
 * @param warn Told once about each font asset that cannot be used.
 */
class UiFonts(
    private val load: (String?) -> SdfFontData,
    private val create: (SdfFontData) -> UiFont = SdfFont::of,
    private val warn: (String) -> Unit,
) {
    private val defaultData by lazy(LazyThreadSafetyMode.NONE) { load(null) }
    private val atlases = HashMap<String, SdfFontData?>()
    private val fonts = HashMap<String, UiFont?>()

    val default: UiFont by lazy(LazyThreadSafetyMode.NONE) { create(defaultData) }

    /** The font asset at [path]; null when it cannot be used. */
    fun fontFor(path: String): UiFont? {
        if (path in fonts) return fonts[path]
        return atlasOf(path)?.let { usable(path) { create(it) } }.also { fonts[path] = it }
    }

    /** The atlas of the font asset at [path], or of the default font when [path] is blank or cannot be used. */
    fun dataFor(path: String?): SdfFontData = path?.takeIf { it.isNotBlank() }?.let(::atlasOf) ?: defaultData

    private fun atlasOf(path: String): SdfFontData? {
        if (path in atlases) return atlases[path]
        return usable(path) { load(path) }.also { atlases[path] = it }
    }

    private fun <T : Any> usable(path: String, make: () -> T): T? =
        runCatching(make).onFailure { warn("UI font $path failed to load: ${it.message}") }.getOrNull()
}
