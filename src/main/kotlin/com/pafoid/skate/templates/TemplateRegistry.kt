package com.pafoid.skate.templates

/** No reflection or plugin discovery: a new template is a new entry here. */
object TemplateRegistry {
    const val DEFAULT_ID = SkateGameTemplate.ID

    private val templates: List<ProjectTemplate> = listOf(
        EmptyTemplate,
        SkateGameTemplate,
        FeatureShowcaseTemplate,
        TetrisTemplate,
        MarbleRunTemplate,
        BigIslandTemplate,
        ParkourTemplate,
        RacingTemplate,
        FpsArenaTemplate,
    )

    /** Kept from the older sample builders, so existing scripts and docs keep working. */
    val sampleNames: Map<String, String> = linkedMapOf(
        FeatureShowcaseTemplate.ID to "FeatureShowcase",
        MarbleRunTemplate.ID to "MarbleRun",
        TetrisTemplate.ID to "Tetris",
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
