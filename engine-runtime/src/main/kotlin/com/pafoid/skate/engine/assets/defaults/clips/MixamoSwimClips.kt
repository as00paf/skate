package com.pafoid.skate.engine.assets.defaults.clips

import com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourClips.Spec

/**
 * The raw FBX files are never committed (Mixamo terms): `tools/scripts/mixamo_swim.sh` copies them from the human's
 * download folder into [BUILD_DIR] and runs `MixamoSwimBuildTest`, which writes the clips.
 *
 * No breaststroke was supplied, so the underwater states reuse the surface clips under their own names. The loops
 * play in place because the swim gameplay moves the body; the dive-in keeps its root movement for gameplay to follow.
 */
object MixamoSwimClips {
    const val DIR = "engine:Animations/Swim/Mixamo/"

    /** Relative to the project, git-ignored. */
    const val BUILD_DIR = "build/mixamo/swim"

    private fun loop(source: String, name: String) = Spec(source, "$name.skanim", name = name, loop = true, rootMotion = false, dir = DIR)

    val SPECS = listOf(
        loop("Treading Water.fbx", "swim_tread"),
        loop("Swimming.fbx", "swim_surface"),
        loop("Swimming.fbx", "swim_under"),
        loop("Treading Water.fbx", "swim_under_idle"),
        // The dive only, from the apex of the jump: gameplay takes over in the air, so the run-up is cut.
        Spec("Run To Dive.fbx", "swim_dive_in.skanim", name = "swim_dive_in", dir = DIR, fromApex = true),
    )
}
