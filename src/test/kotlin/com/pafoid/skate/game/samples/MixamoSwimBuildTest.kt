package com.pafoid.skate.game.samples

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

/**
 * ANI-52: the build step of the Mixamo swim clips. Runs only when `tools/scripts/mixamo_swim.sh` has copied the FBX
 * downloads into [MixamoSwimClips.BUILD_DIR] (they are never committed); it is skipped everywhere else (CI).
 * Writes every clip that is missing or differs, then fails so the new files get committed.
 */
class MixamoSwimBuildTest {
    @Test
    fun BuildFromTheDownloads_WritesTheEngineClips() {
        val source = File(MixamoSwimClips.BUILD_DIR)
        assumeTrue(source.isDirectory, "no Mixamo downloads: run tools/scripts/mixamo_swim.sh")
        assertEquals(emptyList<String>(), MixamoClipBuild.build(source, MixamoSwimClips.SPECS), "written from the downloads: commit them")
    }
}
