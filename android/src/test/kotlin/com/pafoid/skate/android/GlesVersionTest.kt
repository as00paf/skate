package com.pafoid.skate.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlesVersionTest {
    @Test
    fun parse_readsTheVersionFromDriverStrings() {
        assertEquals(GlesVersion(3, 2), GlesVersion.parse("OpenGL ES 3.2 build 1.13@5776728"))
        assertEquals(GlesVersion(3, 1), GlesVersion.parse("OpenGL ES 3.1 (4.5.0 NVIDIA 566.36)"))
        assertEquals(GlesVersion(3, 2), GlesVersion.parse("OpenGL ES 3.2 V@0502.0 (GIT@...)"))
        assertEquals(GlesVersion(1, 1), GlesVersion.parse("OpenGL ES-CM 1.1"))
    }

    @Test
    fun parse_rejectsDesktopAndEmptyStrings() {
        assertNull(GlesVersion.parse("4.6.0 NVIDIA 566.36"))
        assertNull(GlesVersion.parse(""))
        assertNull(GlesVersion.parse(null))
    }

    @Test
    fun versionsCompareByMajorThenMinor() {
        assertTrue(GlesVersion(3, 0) >= GlesVersion.MINIMUM)
        assertFalse(GlesVersion(2, 0) >= GlesVersion.MINIMUM)
        assertTrue(GlesVersion(3, 2) >= GlesVersion.FULL)
        assertFalse(GlesVersion(3, 1) >= GlesVersion.FULL)
        assertTrue(GlesVersion(4, 0) > GlesVersion(3, 9))
        assertEquals("3.0", GlesVersion.MINIMUM.toString())
    }
}
