package com.pafoid.skate.engine.assets.defaults.clips

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * Runs only when `tools/scripts/mixamo_parkour.sh` has copied the FBX downloads into [MixamoParkourClips.BUILD_DIR]
 * (they are never committed); skipped everywhere else. Writes every clip that is missing or differs, then fails so
 * the new files get committed.
 */
class MixamoParkourBuildTest {
    @Test
    fun BuildFromTheDownloads_WritesTheEngineClips() {
        val source = File(MixamoParkourClips.BUILD_DIR)
        assumeTrue(source.isDirectory, "no Mixamo downloads: run tools/scripts/mixamo_parkour.sh")
        assertEquals(emptyList<String>(), MixamoClipBuild.build(source, MixamoParkourClips.ALL), "written from the downloads: commit them")
    }
}
