package com.pafoid.skate.editor.assetstore.providers.catalog

import kotlinx.serialization.Serializable

/** `src/main/resources/assetstore/<provider>.catalog.json`. */
@Serializable
data class PackCatalog(
    val schema: Int = 1,
    val provider: String,
    val author: String,
    val authorUrl: String,
    val license: String,
    /** When a human last checked the pages (no runtime scraping, AST-16 §1). */
    val curated: String,
    val packs: List<CatalogPack>,
)
