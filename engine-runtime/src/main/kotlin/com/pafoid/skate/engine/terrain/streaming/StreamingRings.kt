package com.pafoid.skate.engine.terrain.streaming

/**
 * Within [physics] colliders, within [detail] full data, mesh and scatter, up to [far] the far field. A chunk unloads
 * only past [unloadFactor] × its ring radius. Horizontal distances, to the chunk's box.
 */
data class StreamingRings(
    val physics: Float = 128f,
    val detail: Float = 512f,
    val far: Float = 4000f,
    val unloadFactor: Float = 1.25f,
) {
    init {
        require(physics <= detail) { "The physics ring ($physics m) must lie inside the detail ring ($detail m)" }
    }

    fun scaled(scale: Float) = copy(physics = physics * scale, detail = detail * scale, far = far * scale)

    companion object {
        /** Floor under memory pressure. */
        const val MIN_DETAIL = 256f

        /**
         * Low and Medium shrink the detail and far rings. The physics ring never changes with quality: gameplay must
         * not.
         */
        fun forQuality(quality: String?): StreamingRings = when (quality?.uppercase()) {
            "LOW" -> StreamingRings(detail = 256f, far = 2000f)
            "MEDIUM" -> StreamingRings(detail = 384f, far = 3000f)
            else -> StreamingRings()
        }
    }
}

/** A camera or a `StreamingFocus` entity. */
class Focus {
    var x = 0f
    var z = 0f
    var vx = 0f
    var vz = 0f
    /** False: render rings only (cameras). */
    var physics = true
    var radiusScale = 1f
    var priority = 0

    fun set(x: Float, z: Float, vx: Float = 0f, vz: Float = 0f, physics: Boolean = true, radiusScale: Float = 1f, priority: Int = 0): Focus {
        this.x = x; this.z = z; this.vx = vx; this.vz = vz; this.physics = physics; this.radiusScale = radiusScale; this.priority = priority
        return this
    }
}

/** The editor and the exported game call [applyQuality]; TerrainStreamingSystem uses these unless it pins its own. */
object TerrainStreamingSettings {
    @Volatile
    var rings: StreamingRings = StreamingRings()

    /** Anything but LOW, MEDIUM, HIGH or ULTRA gives the defaults. */
    fun applyQuality(quality: String?) {
        rings = StreamingRings.forQuality(quality)
    }
}
