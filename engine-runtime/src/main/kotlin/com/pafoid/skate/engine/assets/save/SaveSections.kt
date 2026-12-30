package com.pafoid.skate.engine.assets.save

/** Games add their own under [game]. */
object SaveSections {
    const val SCENE = "scene"

    fun terrain(terrainGuid: String): String = "terrain/$terrainGuid"

    /** Scatter respawn timers' clock, a big-endian float. */
    fun terrainTime(terrainGuid: String): String = "terrain-time/$terrainGuid"

    fun terrainTrails(terrainGuid: String): String = "terrain-trails/$terrainGuid"

    fun meshTrails(sceneGuid: String): String = "mesh-trails/$sceneGuid"

    fun game(name: String): String = "game/$name"
}
