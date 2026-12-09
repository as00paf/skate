package com.pafoid.skate.android

/** A GL ES version, read from the driver's `GL_VERSION` string ("OpenGL ES 3.2 build ..."). */
data class GlesVersion(val major: Int, val minor: Int) : Comparable<GlesVersion> {
    override fun compareTo(other: GlesVersion): Int = compareValuesBy(this, other, GlesVersion::major, GlesVersion::minor)

    override fun toString(): String = "$major.$minor"

    companion object {
        /**
         * The oldest GL ES the engine runs on: 3.0, with fallbacks for what 3.1 and 3.2 add (TLG-12 §9 Q2, revised
         * 2026-12-09; AND-10). The emulators on the build host offer 3.0.
         */
        val MINIMUM = GlesVersion(3, 0)

        /** The version the full renderer targets without fallbacks (phones such as the Pixel 8 Pro). */
        val FULL = GlesVersion(3, 2)

        private val PATTERN = Regex("""OpenGL ES(?:-(?:CM|CL))? (\d+)\.(\d+)""")

        /** The version in a `GL_VERSION` string, or null when it is not a GL ES version string. */
        fun parse(glVersion: String?): GlesVersion? {
            val m = PATTERN.find(glVersion ?: return null) ?: return null
            return GlesVersion(m.groupValues[1].toInt(), m.groupValues[2].toInt())
        }
    }
}
