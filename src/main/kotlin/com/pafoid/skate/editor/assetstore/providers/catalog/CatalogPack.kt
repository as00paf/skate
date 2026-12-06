package com.pafoid.skate.editor.assetstore.providers.catalog

import kotlinx.serialization.Serializable

/** A curated pack: one page on the creator's site, downloaded by hand. */
@Serializable
data class CatalogPack(
    val id: String,
    val title: String,
    val pageUrl: String,
    val tags: List<String> = emptyList(),
    /** Formats the pack page lists (curation note only; the import decides from the zip's contents). */
    val formats: List<String> = emptyList(),
    /** Extra zip file name stems that identify this pack. */
    val zipNames: List<String> = emptyList(),
)
