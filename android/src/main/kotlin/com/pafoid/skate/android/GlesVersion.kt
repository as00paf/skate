package com.pafoid.skate.android

/** A GL ES version, read from the driver's `GL_VERSION` string ("OpenGL ES 3.2 build ..."). */
data class GlesVersion(val major: Int, val minor: Int) : Comparable<GlesVersion> {
    override fun compareTo(other: GlesVersion): Int = compareValuesBy(this, other, GlesVersion::major, GlesVersion::minor)

    override fun toString(): String = "$major.$minor"

    companion object {
        /** What the engine renders with (TLG-12, human decision 2026-12-07). */
        val REQUIRED = GlesVersion(3, 2)

        private val PATTERN = Regex("""OpenGL ES(?:-(?:CM|CL))? (\d+)\.(\d+)""")

        /** The version in a `GL_VERSION` string, or null when it is not a GL ES version string. */
        fun parse(glVersion: String?): GlesVersion? {
            val m = PATTERN.find(glVersion ?: return null) ?: return null
            return GlesVersion(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
    }
}
