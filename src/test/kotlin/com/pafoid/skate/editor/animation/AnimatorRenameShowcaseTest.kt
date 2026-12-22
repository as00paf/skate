package com.pafoid.skate.editor.animation

import com.pafoid.skate.editor.operations.AnimationOps
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectFileOps
import com.pafoid.skate.editor.operations.headlessEditorSession
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.assets.prefab.PrefabsGenerator
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.templates.FeatureShowcaseTemplate
import com.pafoid.skate.templates.NewProjectSettings
import com.pafoid.skate.templates.ProjectCreator
import com.pafoid.skate.templates.showcase.FeatureShowcase
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class AnimatorRenameShowcaseTest {
    private val dir = createTempDirectory("ani76").toFile()

    @AfterEach
    fun tearDown() {
        runCatching { dir.deleteRecursively() }
    }

    private fun EditorSession.animator(name: String): Animator {
        val entity = checkNotNull(scene(FeatureShowcase.SCENE_NAME).findFirstByName(name)) { "no $name" }
        return checkNotNull(entity.getComponent<Animator>()) { "$name has no Animator" }
    }

    private fun EditorSession.rename(file: String, newName: String) {
        val result = ProjectFileOps.rename.invoke(this, buildJsonObject {
            put("path", "Assets/Animations/$file")
            put("newName", newName)
        })
        assertTrue(result is OpResult.Ok, "$result")
    }

    private fun session(root: File, block: (EditorSession) -> Unit) {
        val session = headlessEditorSession(root)
        try {
            block(session)
        } finally {
            session.close()
        }
    }

    private fun showcase(): File {
        val settings = NewProjectSettings(template = FeatureShowcaseTemplate.ID, copyEngineDefaults = false)
        val prefabs = PrefabsGenerator(Engine(), loadAssets = false)
        val project = ProjectCreator(Serializer()).create("Renames", dir, settings, prefabs).getOrThrow()
        return File(project.projectPath).parentFile
    }

    @Test
    fun RenamedClipOfAController_ReopenedShowcase_StillPlaysIt() {
        val root = showcase()
        val controller = File(root, "Assets/Animations/${FeatureShowcase.BLEND_CONTROLLER}")
        val clipName = FeatureShowcase.IK_CURVE_CLIP.removeSuffix(".skanim")
        val edited = FeatureShowcase.blendController().copy(
            states = listOf(StateDef(FeatureShowcase.BLEND_STATE, clipName)),
            clips = listOf("Assets/Animations/${FeatureShowcase.IK_CURVE_CLIP}"),
        )
        session(root) {
            val result = AnimationOps.editControllerOp.invoke(it, buildJsonObject {
                put("path", controller.path)
                put("controller", Json.parseToJsonElement(edited.toJson()))
            })
            assertTrue(result is OpResult.Ok, "$result")
            assertFalse(controller.readText().contains(FeatureShowcase.IK_CURVE_CLIP), "no path to the clip is saved")
            it.rename(FeatureShowcase.IK_CURVE_CLIP, "RenamedWeights.skanim")
        }

        session(root) {
            val animator = it.animator(FeatureShowcase.BLEND_CHARACTER)
            assertEquals(listOf(clipName), animator.controllerClips.map { clip -> clip.name })
            assertEquals(FeatureShowcase.BLEND_STATE, animator.stateMachine?.currentState)
        }
    }

    @Test
    fun RenamedControllerAndClip_ReopenedShowcase_StillPlaysBoth() {
        val root = showcase()
        val animations = File(root, "Assets/Animations")
        session(root) {
            val machine = it.animator(FeatureShowcase.BLEND_CHARACTER).stateMachine
            assertNotNull(machine, "the controller runs before the rename")
            it.rename(FeatureShowcase.BLEND_CONTROLLER, "Renamed.controller.json")
            it.rename(FeatureShowcase.IK_CURVE_CLIP, "RenamedWeights.skanim")
        }

        session(root) {
            val blend = it.animator(FeatureShowcase.BLEND_CHARACTER)
            val controller = blend.controllerPath?.let { path -> File(path).canonicalFile }
            assertEquals(File(animations, "Renamed.controller.json").canonicalFile, controller)
            assertNotNull(blend.stateMachine, "the renamed controller runs")

            val clip = it.animator(FeatureShowcase.IK_CURVE_CHARACTER).animations.single()
            assertEquals(File(animations, "RenamedWeights.skanim").canonicalFile, File(clip.path).canonicalFile)
            assertTrue(clip.ikWeights.isNotEmpty(), "the renamed clip is loaded")
        }
    }
}
