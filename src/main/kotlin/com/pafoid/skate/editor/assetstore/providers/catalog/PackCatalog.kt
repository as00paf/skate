package com.pafoid.skate.editor.assetstore.providers.catalog

import kotlinx.serialization.Serializable

@Serializable
data class PackCatalog(
    val schema: Int = 1,
    val provider: String,
    val author: String,
    val authorUrl: String,
    val license: String,
    val curated: String,
    val packs: List<CatalogPack>,
)
