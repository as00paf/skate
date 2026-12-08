package com.pafoid.skate.game.samples

import com.pafoid.skate.game.samples.MixamoParkourClips.Spec

/**
 * The Mixamo swim clips (ANI-52, GPL-29 §6.1): treading water, the surface stroke, their underwater copies and the
 * running dive-in, authored as `.skanim` clips like [MixamoParkourClips].
 *
 * The raw FBX files are never committed (Mixamo terms): `tools/scripts/mixamo_swim.sh` copies them from the human's
 * download folder into [BUILD_DIR] and runs `MixamoSwimBuildTest`, which writes the clips. They are on the Mixamo rig
 * James uses, so they play on him as they are.
 *
 * The loops play in place (hips height kept): the swim gameplay moves the body. No breaststroke was supplied, so the
 * underwater states reuse the surface clips under their own names (`swim_under` is pitched by `swimPitch`,
 * `swim_under_idle` plays slower). The dive-in keeps its root movement (the dive arc) for gameplay to
 * follow, from the jump's apex (ANI-55).
 */
object MixamoSwimClips {
    /** Where the authored clips are (engine files). */
    const val DIR = "engine:Animations/Swim/Mixamo/"

    /** Where the build script copies the FBX downloads, relative to the project (git-ignored). */
    const val BUILD_DIR = "build/mixamo/swim"

    private fun loop(source: String, name: String) = Spec(source, "$name.skanim", name = name, loop = true, rootMotion = false, dir = DIR)

    val SPECS = listOf(
        loop("Treading Water.fbx", "swim_tread"),
        loop("Swimming.fbx", "swim_surface"),
        loop("Swimming.fbx", "swim_under"),
        loop("Treading Water.fbx", "swim_under_idle"),
        // ANI-55: the dive only, from the apex of the jump to the end: gameplay takes over in the air (SwimDive follows
        // the root movement from the clip's highest point, here its first frame), so the run-up is cut.
        Spec("Run To Dive.fbx", "swim_dive_in.skanim", name = "swim_dive_in", dir = DIR, fromApex = true),
    )
}
