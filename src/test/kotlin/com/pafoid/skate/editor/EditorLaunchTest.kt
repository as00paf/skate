package com.pafoid.skate.editor

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class EditorLaunchTest {
    private fun parse(vararg args: String, env: Map<String, String> = emptyMap()) = EditorLaunch.parse(arrayOf(*args), env)

    @Test
    fun Parse_NoArgsNoEnv_IsEmpty() {
        val launch = parse()
        assertEquals(EditorLaunch.NONE, launch)
        assertTrue(launch.isEmpty)
    }

    @Test
    fun Parse_AllFlags_ReadsProjectSceneAndPlay() {
        assertEquals(
            EditorLaunch(project = "C:/games/Demo", scene = "Park", play = true),
            parse("--project", "C:/games/Demo", "--scene", "Park", "--play"),
        )
    }

    @Test
    fun Parse_EqualsForm_ReadsValues() {
        assertEquals(
            EditorLaunch(project = "Demo/Demo.skateproject", scene = "Main Scene", play = true),
            parse("--project=Demo/Demo.skateproject", "--scene=Main Scene", "--play=1"),
        )
    }

    @Test
    fun Parse_EnvironmentOnly_FallsBack() {
        val env = mapOf("SKATE_EDITOR_PROJECT" to "/p", "SKATE_EDITOR_SCENE" to "Park", "SKATE_EDITOR_PLAY" to "1")
        assertEquals(EditorLaunch(project = "/p", scene = "Park", play = true), parse(env = env))
    }

    @Test
    fun Parse_ArgumentsWinOverEnvironment() {
        val env = mapOf("SKATE_EDITOR_PROJECT" to "/env", "SKATE_EDITOR_SCENE" to "EnvScene")
        assertEquals(EditorLaunch(project = "/arg", scene = "ArgScene"), parse("--project", "/arg", "--scene", "ArgScene", env = env))
    }

    @Test
    fun Parse_PlayEnvOtherThanTrue_DoesNotPlay() {
        assertFalse(parse(env = mapOf("SKATE_EDITOR_PLAY" to "0")).play)
        assertFalse(parse(env = mapOf("SKATE_EDITOR_PLAY" to "")).play)
        assertTrue(parse(env = mapOf("SKATE_EDITOR_PLAY" to "true")).play)
    }

    @Test
    fun Parse_BlankEnvironment_IsIgnored() {
        assertTrue(parse(env = mapOf("SKATE_EDITOR_PROJECT" to " ", "SKATE_EDITOR_SCENE" to "")).isEmpty)
    }

    @Test
    fun Parse_FlagMissingItsValue_IsIgnoredAndTheNextFlagStillReads() {
        val launch = parse("--project", "--play")
        assertEquals(null, launch.project)
        assertTrue(launch.play)
        assertEquals(listOf("--project"), launch.ignored)
    }

    @Test
    fun Parse_UnknownArguments_AreReportedNotFatal() {
        val launch = parse("--verbose", "--scene", "Park", "stray")
        assertEquals("Park", launch.scene)
        assertEquals(listOf("--verbose", "stray"), launch.ignored)
    }

    @Test
    fun Parse_Script_FromArgumentOrEnvironment_AloneLeavesTheLaunchEmpty() {
        assertEquals("C:/s/ui.jsonl", parse("--script", "C:/s/ui.jsonl").script)
        assertEquals("env.jsonl", parse(env = mapOf(EditorLaunch.SCRIPT_ENV to "env.jsonl")).script)
        val both = parse("--script=arg.jsonl", env = mapOf(EditorLaunch.SCRIPT_ENV to "env.jsonl"))
        assertEquals("arg.jsonl", both.script)
        assertTrue(both.isEmpty, "a script alone does not change what opens")
        assertEquals(null, parse().script)
    }

    @Test
    fun Parse_Input_FromArgumentOrEnvironment_AloneLeavesTheLaunchEmpty() {
        assertEquals("C:/s/jump.jsonl", parse("--input", "C:/s/jump.jsonl").input)
        assertEquals("env.jsonl", parse(env = mapOf(EditorLaunch.INPUT_ENV to "env.jsonl")).input)
        val both = parse("--input=arg.jsonl", "--play", env = mapOf(EditorLaunch.INPUT_ENV to "env.jsonl"))
        assertEquals("arg.jsonl", both.input)
        assertTrue(both.play)
        assertTrue(parse("--input", "arg.jsonl").isEmpty, "an input timeline alone does not change what opens")
        assertEquals(null, parse().input)
    }
}
