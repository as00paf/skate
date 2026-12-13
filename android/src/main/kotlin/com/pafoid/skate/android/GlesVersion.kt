package com.pafoid.skate.android

data class GlesVersion(val major: Int, val minor: Int) : Comparable<GlesVersion> {
    override fun compareTo(other: GlesVersion): Int = compareValuesBy(this, other, GlesVersion::major, GlesVersion::minor)

    override fun toString(): String = "$major.$minor"

    companion object {
        /** What 3.1 and 3.2 add has fallbacks. */
        val MINIMUM = GlesVersion(3, 0)

        /** No fallbacks needed. */
        val FULL = GlesVersion(3, 2)

        private val PATTERN = Regex("""OpenGL ES(?:-(?:CM|CL))? (\d+)\.(\d+)""")

        /** Null when it is not a GL ES version string. */
        fun parse(glVersion: String?): GlesVersion? {
            val m = PATTERN.find(glVersion ?: return null) ?: return null
            return GlesVersion(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
    }
}
