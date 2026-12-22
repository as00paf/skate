package com.pafoid.skate.android

data class GlesVersion(val major: Int, val minor: Int) : Comparable<GlesVersion> {
    override fun compareTo(other: GlesVersion): Int = compareValuesBy(this, other, GlesVersion::major, GlesVersion::minor)

    override fun toString(): String = "$major.$minor"

    companion object {
        val MINIMUM = GlesVersion(3, 0)

        val FULL = GlesVersion(3, 2)

        private val PATTERN = Regex("""OpenGL ES(?:-(?:CM|CL))? (\d+)\.(\d+)""")

        fun parse(glVersion: String?): GlesVersion? {
            val m = PATTERN.find(glVersion ?: return null) ?: return null
            return GlesVersion(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
    }
}
