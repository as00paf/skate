package com.pafoid.skate.editor.assetstore.providers.catalog

import kotlinx.serialization.Serializable

@Serializable
data class CatalogPack(
    val id: String,
    val title: String,
    val pageUrl: String,
    val tags: List<String> = emptyList(),
    val formats: List<String> = emptyList(),
    val zipNames: List<String> = emptyList(),
)
