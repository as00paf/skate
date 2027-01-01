package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.core.DebrisSettings
import com.pafoid.skate.engine.render.MsaaSettings
import com.pafoid.skate.engine.render.lod.LodSettings
import com.pafoid.skate.engine.render.post.PostProcessConfig
import com.pafoid.skate.engine.render.renderer.passes.PostProcessQuality
import com.pafoid.skate.engine.render.shadow.ShadowQualityLevel
import com.pafoid.skate.engine.render.shadow.ShadowSettings
import com.pafoid.skate.engine.render.texture.TextureQualityLevel
import com.pafoid.skate.engine.render.texture.TextureQualitySettings
import com.pafoid.skate.engine.settings.GraphicsSettings
import com.pafoid.skate.templates.EmptyTemplate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class CaptureQualityTest {
    private val dir = createTempDirectory("skate-capture-quality").toFile()

    private data class Graphics(
        val post: PostProcessQuality = PostProcessConfig.shared.quality,
        val shadows: ShadowQualityLevel = ShadowSettings.quality,
        val textures: TextureQualityLevel = TextureQualitySettings.level,
        val msaa: Int = MsaaSettings.samples,
        val lodBias: Int? = LodSettings.bias,
        val debris: Int = DebrisSettings.maxActiveDebris,
    )

    private val drawnWith = ArrayList<Graphics>()

    private val host = object : RenderHost {
        override fun capture(request: CaptureRequest): CaptureOutcome {
            request.quality.graphics(request.project).applyToEngine()
            drawnWith += Graphics()
            val run = ScenePlayer.Run(request.lastFrame, 1.0, emptyList())
            return CaptureOutcome(emptyList(), null, run, emptyList(), emptyList())
        }

        override fun close() = Unit
    }

    @AfterEach
    fun cleanup() {
        CaptureGraphics(GraphicsSettings(), PostProcessQuality.MEDIUM).applyToEngine()
        runCatching { dir.deleteRecursively() }
    }

    private fun EditorSession.call(op: Operation<*>, args: String): OpResult =
        op.invoke(this, Json.parseToJsonElement(args).jsonObject)

    private fun EditorSession.ok(op: Operation<*>, args: String) {
        val result = call(op, args)
        assertTrue(result is OpResult.Ok, "${op.id} $args: $result")
    }

    private fun <T> inSession(project: File? = null, body: EditorSession.() -> T): T {
        val session = if (project == null) {
            emptyHeadlessEditorSession({ host }) { _, _ -> }
        } else {
            headlessEditorSession(project, { host }) { _, _ -> }
        }
        return try {
            session.body()
        } finally {
            session.close()
        }
    }

    @Test
    fun Captures_IgnoreTheProjectsGraphics_SavedOrNot_UnlessAskedForThem() {
        val fresh = Graphics()
        val file = inSession {
            ok(
                ProjectLifecycleOps.create,
                """{"name":"Low","folder":"${dir.invariantSeparatorsPath}","template":"${EmptyTemplate.ID}",
                    "copyEngineDefaults":false}""",
            )
            ok(ProjectSettingsOps.setGraphicsQuality, """{"quality":"LOW"}""")
            ok(ProjectSettingsOps.setShadowQuality, """{"quality":"HIGH"}""")
            ok(ProjectSettingsOps.setTextureQuality, """{"quality":"LOW"}""")
            ok(ProjectSettingsOps.setMsaaSamples, """{"samples":2}""")
            ok(ProjectSettingsOps.setLod, """{"bias":1}""")
            captureBothWays()
            save()
            projectFile
        }
        inSession(file) { captureBothWays() }

        val low = Graphics(
            PostProcessQuality.LOW, ShadowQualityLevel.HIGH, TextureQualityLevel.LOW, msaa = 2, lodBias = 1,
            debris = DebrisSettings.budgetFor("LOW"),
        )
        assertEquals(listOf(fresh, low, fresh, low), drawnWith)
        assertEquals(PostProcessQuality.MEDIUM, fresh.post)
    }

    private fun EditorSession.captureBothWays() {
        ok(CaptureOps.capture, "{}")
        ok(CaptureOps.record, """{"frames":1,"format":"frames","sheet":0,"quality":"project"}""")
    }

    @Test
    fun SceneRun_PlaysWithTheSameGraphicsBudgets_AfterTheSessionChangedThem() {
        val fresh = Graphics()
        inSession {
            ok(
                ProjectLifecycleOps.create,
                """{"name":"Run","folder":"${dir.invariantSeparatorsPath}","template":"${EmptyTemplate.ID}",
                    "copyEngineDefaults":false}""",
            )
            ok(ProjectSettingsOps.setGraphicsQuality, """{"quality":"LOW"}""")
            ok(QueryOps.sceneRun, """{"frames":1}""")
        }
        assertEquals(fresh, Graphics())
    }

    @Test
    fun Quality_RefusesAnythingElse() {
        val failure = runCatching { CaptureQuality.of("high") }.exceptionOrNull()
        assertTrue(failure is OpFailure && "medium or project" in failure.message.orEmpty(), "$failure")
    }
}
