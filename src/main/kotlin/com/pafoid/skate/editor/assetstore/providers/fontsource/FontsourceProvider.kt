package com.pafoid.skate.editor.assetstore.providers.fontsource

import com.pafoid.skate.editor.assetstore.AssetStoreProvider
import com.pafoid.skate.editor.assetstore.DownloadItem
import com.pafoid.skate.editor.assetstore.DownloadPlan
import com.pafoid.skate.editor.assetstore.ImportEntry
import com.pafoid.skate.editor.assetstore.ImportPlan
import com.pafoid.skate.editor.assetstore.LicenseCatalog
import com.pafoid.skate.editor.assetstore.SourceFormat
import com.pafoid.skate.editor.assetstore.StoreAssetDetails
import com.pafoid.skate.editor.assetstore.StoreAssetKind
import com.pafoid.skate.editor.assetstore.StoreAssetRef
import com.pafoid.skate.editor.assetstore.StoreAssetSummary
import com.pafoid.skate.editor.assetstore.StoreFormats
import com.pafoid.skate.editor.assetstore.StoreHttp
import com.pafoid.skate.editor.assetstore.StorePage
import com.pafoid.skate.editor.assetstore.StorePaths
import com.pafoid.skate.editor.assetstore.StoreQuery
import com.pafoid.skate.editor.assetstore.StoreVariant
import com.pafoid.skate.editor.assetstore.providers.getOk
import com.pafoid.skate.engine.assets.serialization.lenientJson
import com.pafoid.skate.engine.assets.serialization.obj
import com.pafoid.skate.engine.assets.serialization.string
import com.pafoid.skate.engine.assets.serialization.strings
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.IOException

class FontsourceProvider(
    private val http: StoreHttp,
    private val apiBase: String = API_BASE,
    private val json: Json = lenientJson,
) : AssetStoreProvider {
    override val id = ID
    override val displayNameKey = "assetstore.provider.fontsource"
    override val kinds = setOf(StoreAssetKind.FONT)
    override val poweredByKey = "assetstore.provider.fontsource.powered_by"

    private class Family(val id: String, val family: String, val category: String?, val license: String?)

    @Volatile private var catalog: List<Family>? = null

    override fun search(query: StoreQuery): StorePage {
        val words = query.text.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }.take(MAX_WORDS)
        val visible = catalog().filter { f ->
            val haystack = "${f.family} ${f.id} ${f.category.orEmpty()}".lowercase()
            words.all { it in haystack } && query.licenseFilter.accepts(LicenseCatalog.lookup(f.license))
        }
        val offset = query.cursor?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val end = minOf(visible.size, offset + query.pageSize)
        val page = if (offset >= end) emptyList() else visible.subList(offset, end)
        val items = page.map { summary(it.id, it.family, it.license) }
        return StorePage(items, end.takeIf { it < visible.size }?.toString(), visible.size)
    }

    override fun pageUrl(ref: StoreAssetRef): String = "$SITE/fonts/${ref.sourceId}"

    override fun details(ref: StoreAssetRef): StoreAssetDetails {
        val font = fetchFont(ref.sourceId)
        val family = font.string("family") ?: ref.sourceId
        val license = LicenseCatalog.lookup(font.string("license"))
        val styles = styles(font)
        val subset = font.string("defSubset")
        val all = StoreVariant(ALL_STYLES, SourceFormat.TTF, "all (${styles.size})", null)
        val variants = styles.map { s -> StoreVariant(variantId(s), SourceFormat.TTF, label(s), null) } +
            listOfNotNull(all.takeIf { styles.size > 1 })
        val category = font.string("category")
        return StoreAssetDetails(
            summary = summary(ref.sourceId, family, font.string("license"))
                .copy(ref = StoreAssetRef(ID, ref.sourceId, font.string("version"))),
            description = listOfNotNull(category, subset?.let { "subset: $it" }).joinToString(", ").ifEmpty { null },
            sourceUrl = pageUrl(ref),
            authors = emptyList(),
            license = license,
            variants = variants,
            tags = listOfNotNull(category) + font.strings("subsets"),
            blocker = if (styles.isEmpty()) "$family has no TrueType files" else null,
        )
    }

    override fun resolveDownload(details: StoreAssetDetails, variant: StoreVariant): DownloadPlan {
        val sourceId = details.summary.ref.sourceId
        val font = fetchFont(sourceId)
        val styles = styles(font)
        val wanted = if (variant.id == ALL_STYLES) styles else styles.filter { variantId(it) == variant.id }
        require(wanted.isNotEmpty()) { "Unknown variant ${variant.id}" }
        val slug = StorePaths.slug(sourceId)
        return DownloadPlan(wanted.map { s -> DownloadItem(s.url, "$slug-${s.weight}-${s.style}.ttf") })
    }

    override fun importPlan(details: StoreAssetDetails, variant: StoreVariant, staged: List<String>): ImportPlan =
        ImportPlan(staged.filter { StoreFormats.extension(it) in StoreFormats.FONTS }.map { ImportEntry(it, it) })

    internal class Style(val weight: Int, val style: String, val url: String) {
        val isRegular: Boolean get() = weight == REGULAR && style == NORMAL
    }

    internal fun styles(font: JsonObject): List<Style> {
        val defSubset = font.string("defSubset")
        return font.obj("variants").orEmpty().flatMap { (weight, byStyle) ->
            val w = weight.toIntOrNull() ?: return@flatMap emptyList()
            (byStyle as? JsonObject).orEmpty().mapNotNull { (style, bySubset) ->
                val subsets = bySubset as? JsonObject ?: return@mapNotNull null
                val subset = defSubset?.let { subsets.obj(it) } ?: subsets.values.firstOrNull() as? JsonObject
                val url = subset?.obj("url")?.string("ttf")?.takeIf { it.startsWith("https://") }
                    ?: return@mapNotNull null
                Style(w, style, url).takeIf { StorePaths.isSafeSegment(style) }
            }
        }.sortedWith(compareBy({ !it.isRegular }, { it.weight }, { it.style != NORMAL }))
    }

    private fun catalog(): List<Family> = catalog ?: run {
        val text = http.getOk("$apiBase/fonts") { "Fontsource HTTP ${it.status}: ${it.text.take(200)}" }.text
        val list = json.parseToJsonElement(text) as? JsonArray
            ?: throw IOException("Fontsource: font list is not an array")
        list.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val id = o.string("id")?.takeIf(StorePaths::isSafeSegment) ?: return@mapNotNull null
            Family(id, o.string("family") ?: id, o.string("category"), o.string("license"))
        }.sortedBy { it.family.lowercase() }.also { catalog = it }
    }

    private fun fetchFont(sourceId: String): JsonObject {
        require(StorePaths.isSafeSegment(sourceId)) { "Bad font id: $sourceId" }
        val text = http.getOk("$apiBase/fonts/$sourceId") { "Fontsource HTTP ${it.status}: ${it.text.take(200)}" }.text
        return json.parseToJsonElement(text).jsonObject
    }

    private fun summary(sourceId: String, family: String, license: String?) = StoreAssetSummary(
        ref = StoreAssetRef(ID, sourceId),
        title = family,
        kind = StoreAssetKind.FONT,
        thumbnailUrl = null,
        license = LicenseCatalog.lookup(license),
    )

    companion object {
        const val ID = "fontsource"
        const val API_BASE = "https://api.fontsource.org/v1"
        const val SITE = "https://fontsource.org"

        const val ALL_STYLES = "ttf-all"
        private const val REGULAR = 400
        private const val NORMAL = "normal"
        private const val MAX_WORDS = 8

        internal fun variantId(s: Style) = "ttf-${s.weight}-${s.style}"

        internal fun label(s: Style) = if (s.style == NORMAL) "${s.weight}" else "${s.weight} ${s.style}"
    }
}
