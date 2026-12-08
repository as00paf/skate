package com.pafoid.skate.game.samples

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ANI-51: the build step of the Mixamo parkour clips. Runs only when `tools/scripts/mixamo_parkour.sh` has copied the
 * FBX downloads into [MixamoParkourClips.BUILD_DIR] (they are never committed); it is skipped everywhere else (CI).
 * Writes every clip that is missing or differs, then fails so the new files get committed.
 */
class MixamoParkourBuildTest {
    @Test
    fun BuildFromTheDownloads_WritesTheEngineClips() {
        val source = File(MixamoParkourClips.BUILD_DIR)
        assumeTrue(source.isDirectory, "no Mixamo downloads: run tools/scripts/mixamo_parkour.sh")
        assertEquals(emptyList<String>(), MixamoClipBuild.build(source, MixamoParkourClips.ALL), "written from the downloads: commit them")
    }
}
