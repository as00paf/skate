package com.pafoid.skate.engine.animation.graph

import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.assets.data.models.animations.Animation
import com.pafoid.skate.engine.assets.data.models.animations.Bone
import com.pafoid.skate.engine.assets.data.models.animations.Skeleton
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.gameplay.CharacterConfigs
import org.joml.Matrix4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ControllerFormatTest {

    private val skeleton = Skeleton(Bone(0, "root", Matrix4f().translation(0f, 2f, 0f)), 1)
    private val logger = LoggerService()

    private fun skaterJson() = checkNotNull(CharacterConfigs.readText(Assets.Configs.SKATER_CONTROLLER))

    @Test
    fun NewFields_RoundTrip() {
        val asset = AnimationControllerAsset(
            "c", "idle", listOf(StateDef("idle", ""), StateDef("walk", "walk")),
            listOf(TransitionDef("idle", "walk", listOf(TransitionCondition("speed", ConditionOp.GREATER, 1f)))),
            parameters = listOf(ParameterDef("speed", ParameterType.FLOAT, 0.5f), ParameterDef("jump", ParameterType.TRIGGER)),
            layout = mapOf("idle" to NodePos(0f, 0f), ANY_STATE_NODE to NodePos(-200f, -100f)),
            clips = listOf("Animations/walk.skanim"),
        )
        val back = animationControllerFromJson(asset.toJson())
        assertEquals(asset, back)
        assertEquals(1, back.version)
    }

    @Test
    fun SavedText_IsPrettyPrintedWithEveryDefault() {
        val text = AnimationControllerAsset("c", "idle", listOf(StateDef("idle", "walk", speed = 1.5f))).toJson()
        assertEquals(
            """
            {
                "name": "c",
                "defaultState": "idle",
                "states": [
                    {
                        "name": "idle",
                        "motion": "walk",
                        "speed": 1.5,
                        "loop": true,
                        "events": [],
                        "ik": {},
                        "pinRoot": false,
                        "mirrorBy": ""
                    }
                ],
                "transitions": [],
                "motions": {},
                "poses": {},
                "clipFits": {},
                "version": 1,
                "parameters": [],
                "layout": {},
                "clips": [],
                "tilts": [],
                "layers": [],
                "turnAround": null
            }
            """.trimIndent(),
            text,
        )
        val withUnknownKey = text.replaceFirst("{", "{ \"addedLater\": [1],")
        assertEquals(text, animationControllerFromJson(withUnknownKey).toJson(), "an unknown key is ignored")
    }

    @Test
    fun OldFiles_LoadUnchanged_AndInferTheirParameters() {
        val skater = animationControllerFromJson(skaterJson())
        assertEquals(1, skater.version, "files without a version read as 1")
        assertTrue(skater.parameters.isEmpty() && skater.layout.isEmpty())
        val flips = listOf("kickflip", "heelflip", "shove_it", "fs_shove_it", "shove_it_360", "fs_shove_it_360")
        val steps = listOf("throw_down", "step_off").flatMap { listOf(it, "${it}_walk", "${it}_run") }
        val landings = listOf("soft", "hard", "sketchy").flatMap { listOf("land_$it", "land_${it}_low") }
        val bails = listOf("", "_toe", "_heel")
            .flatMap { way -> listOf("", "_walk", "_run").map { "bail_run$way$it" } } +
            listOf("bail_fall", "get_up_front", "get_up_back")
        val manuals = listOf("manual", "nose_manual").flatMap { listOf(it, "${it}_flat", "${it}_steep") }
        val grabs = listOf("melon", "indy", "double", "nose", "tail", "rocket").map { "grab_$it" }
        val grinds = grabs + listOf("grind", "five_o", "nosegrind", "boardslide", "boardslide_back")
        assertEquals(listOf("ride", "ride_low", "carve_toe", "carve_heel").map(::skateClip) +
            listOf("push", "push_start", "push_mongo", "push_mongo_start").map(::skateClip) +
            listOf("brake_in", "brake", "brake_out", "ollie", "crouch", "crouch_low").map(::skateClip) +
            (listOf("ollie_pop") + flips + flips.map { "late_$it" }).map(::skateClip) +
            (listOf("land", "land_low") + steps + "air" + landings + bails + grinds + manuals).map(::skateClip) +
            listOf("swim_tread", "swim_surface", "swim_under_idle", "swim_under", "swim_dive_in").map { "engine:Animations/Swim/Mixamo/$it.skanim" } +
            "engine:Animations/Parkour/Mixamo/parkour_climb_up.skanim" +
            listOf("idle", "walk").map { "engine:Animations/Parkour/parkour_crouch_$it.skanim" } +
            listOf("run_slide", "crawl", "balance").map { "engine:Animations/Parkour/Mixamo/parkour_$it.skanim" },
            skater.clips,
        )
        val inferred = ControllerParameters.effective(skater)
        assertTrue(inferred.isNotEmpty())
        val floats = inferred.filter { it.type == ParameterType.FLOAT }.map { it.name }.toSet()
        val asked = setOf(
            "speed", "carve", "swimSpeed", "footSpeed", "manualBalance", "swimPitch", "spinLead", "backward",
            "landImpact", "landCrooked", "bailSide",
        )
        assertEquals(asked, floats)
        assertTrue(inferred.filter { it.type != ParameterType.FLOAT }.all { it.type == ParameterType.BOOL }, "every skater condition is '<state> TRUE'")
        assertTrue(skater.warnings().isEmpty(), "nothing declared, every state has a clip: no warnings")
    }

    @Test
    fun Warnings_AreSeparateFromErrors() {
        val asset = AnimationControllerAsset(
            "c", "a", listOf(StateDef("a", ""), StateDef("b", "clip")),
            listOf(
                TransitionDef("a", "b", listOf(TransitionCondition("speed", ConditionOp.TRUE))),
                TransitionDef("b", "a", listOf(TransitionCondition("ghost", ConditionOp.GREATER))),
            ),
            parameters = listOf(ParameterDef("speed", ParameterType.FLOAT)),
        )
        assertTrue(asset.issues(setOf("clip")).isEmpty(), "an empty motion is not an error")
        val warnings = asset.warnings()
        assertEquals(3, warnings.size, warnings.joinToString())
        assertTrue(warnings[0].contains("no clip"))
        assertTrue(warnings.any { it.contains("'ghost'") })
        assertTrue(warnings.any { it.contains("'speed' is a float") })
    }

    @Test
    fun Validation_RejectsDuplicateParametersAndBlankStates() {
        assertThrows<IllegalArgumentException> {
            AnimationControllerAsset("c", "a", listOf(StateDef("a", "")), parameters = listOf(ParameterDef("p", ParameterType.BOOL), ParameterDef("p", ParameterType.FLOAT)))
        }
        assertThrows<IllegalArgumentException> { AnimationControllerAsset("c", " ", listOf(StateDef(" ", ""))) }
    }

    @Test
    fun Runtime_SeedsDefaults_AndPlaysTheRestPoseWithoutAClip() {
        val asset = AnimationControllerAsset(
            "c", "idle", listOf(StateDef("idle", ""), StateDef("run", "")),
            listOf(TransitionDef("idle", "run", listOf(TransitionCondition("fast", ConditionOp.TRUE)), duration = 0f)),
            parameters = listOf(ParameterDef("speed", ParameterType.FLOAT, 2.5f), ParameterDef("fast", ParameterType.BOOL, 1f)),
        )
        val machine = AnimationStateMachine(asset, emptyMap(), 1)
        assertEquals(2.5f, machine.parameters.getFloat("speed"))
        assertEquals(1f, machine.pose.rotations[3], "identity rest pose")
        machine.update(0.1f)
        assertEquals("run", machine.currentState, "the bool default 'on' fires the transition")
        assertEquals(RestMotion.DURATION, machine.motionOf("run").duration(machine.parameters))
    }

    @Test
    fun Animator_RestPoseIsTheBindPose(@TempDir dir: File) {
        val file = File(dir, "c.controller.json").apply {
            writeText(AnimationControllerAsset("c", "idle", listOf(StateDef("idle", ""))).toJson())
        }
        val animator = Animator().apply { controllerPath = file.path }
        assertTrue(animator.resolveController(logger, skeleton))
        assertEquals(2f, animator.stateMachine?.pose?.translations?.get(1), "the bone's bind translation")
    }

    @Test
    fun Animator_LoadsTheControllersOwnClips_AndAClipOnTheAnimatorWins(@TempDir dir: File) {
        val asset = AnimationControllerAsset(
            "c", "idle", listOf(StateDef("idle", "idle"), StateDef("flip", "kickflip")),
            clips = listOf("Animations/kickflip.skanim", "Animations/idle.skanim"),
        )
        val file = File(dir, "c.controller.json").apply { writeText(asset.toJson()) }
        val own = Animation("idle", emptyList(), 2f, "idle.glb")
        val animator = Animator(animations = mutableListOf(own)).apply { controllerPath = file.path }
        val loaded = mutableListOf<String>()
        val ok = animator.resolveController(logger, skeleton, loadClip = { path ->
            loaded += path
            Animation(path.substringAfterLast('/').substringBefore('.'), emptyList(), 1f, path)
        })
        assertTrue(ok)
        assertEquals(listOf("Animations/kickflip.skanim", "Animations/idle.skanim"), loaded)
        assertEquals(listOf("kickflip"), animator.controllerClips.map { it.name })
        val idleDuration = animator.stateMachine?.motionOf("idle")?.duration(AnimParameters())
        assertEquals(2f, idleDuration, "the Animator's own idle wins")

        assertFalse(animator.resolveController(logger, skeleton, loadClip = { null }), "a missing listed clip fails like a missing clip")
    }

    private fun skateClip(name: String) = "engine:Animations/Skate/skate_$name.skanim"
}
