package com.pafoid.skate.engine.assets.save

/** Well-known section names, so writers and readers agree. Games add their own under [game]. */
object SaveSections {
    const val SCENE = "scene"

    fun terrain(terrainGuid: String): String = "terrain/$terrainGuid"

    fun terrainTrails(terrainGuid: String): String = "terrain-trails/$terrainGuid"

    fun game(name: String): String = "game/$name"
}
