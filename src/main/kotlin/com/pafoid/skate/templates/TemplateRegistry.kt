package com.pafoid.skate.templates

object TemplateRegistry {
    const val DEFAULT_ID = SkateGameTemplate.ID

    private val templates: List<ProjectTemplate> = listOf(
        EmptyTemplate,
        SkateGameTemplate,
        FeatureShowcaseTemplate,
        FallingBlocksTemplate,
        MarbleRunTemplate,
        BigIslandTemplate,
        ParkourTemplate,
        RacingTemplate,
        FpsArenaTemplate,
    )

    val sampleNames: Map<String, String> = linkedMapOf(
        FeatureShowcaseTemplate.ID to "FeatureShowcase",
        MarbleRunTemplate.ID to "MarbleRun",
        FallingBlocksTemplate.ID to "FallingBlocks",
        BigIslandTemplate.ID to "BigIsland",
        ParkourTemplate.ID to "Parkour",
        RacingTemplate.ID to "Racing",
        FpsArenaTemplate.ID to "FpsArena",
    )

    fun all(): List<ProjectTemplate> = templates

    fun ids(): List<String> = templates.map { it.id }

    fun get(id: String): ProjectTemplate? = templates.firstOrNull { it.id == id }

    fun require(id: String): ProjectTemplate =
        get(id) ?: throw IllegalArgumentException("Unknown template '$id' (available: ${ids().joinToString()})")
}
