package com.pafoid.skate.templates

import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.ProjectLifecycleOps
import com.pafoid.skate.editor.operations.ScenePlayer
import com.pafoid.skate.editor.operations.emptyHeadlessEditorSession
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.ScenePlaySnapshot
import com.pafoid.skate.engine.ecs.components.TerrainComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.input.KeyAction
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.testing.orFail
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.math.abs

private const val SETTLE_FRAMES = 900
private const val BREAK_FRAMES = 30
private const val THROW_FRAMES = 180
private const val VIEW_METRES = 200f
private const val TREES_IN_VIEW = 50

class BigIslandFirstViewTest {

    private fun Scene.named(name: String) = getAllChildren().first { it.name == name }

    private fun Scene.status() = named(BigIslandTemplate.STATUS_TEXT).requireComponent<UITextComponent>().key

    private fun Scene.crates() = getAllChildren().filter { it.name == BigIslandTemplate.CRATE }

    private fun Scene.treesInView(): Int {
        val view = BigIslandTemplate.startView()
        val turn = Math.toRadians(view.rotation.y.toDouble())
        val ahead = Vector3f(Math.sin(turn).toFloat(), 0f, -Math.cos(turn).toFloat())
        val runtime = named(BigIslandTemplate.TERRAIN).requireComponent<TerrainComponent>().runtime
        val rules = runtime.generator.orFail().scatterEntries.map { it.rule }
        return runtime.chunks.flatMap { it.scatter }.count { item ->
            val forward = (item.x - view.position.x) * ahead.x + (item.z - view.position.z) * ahead.z
            val aside = (item.x - view.position.x) * ahead.z - (item.z - view.position.z) * ahead.x
            rules[item.rule].foliageType.isNotEmpty() && forward in 0f..VIEW_METRES && abs(aside) < forward
        }
    }

    @Test
    fun NewProject_StartsAmongTrees_AndBBreaksTheCrateInTheCrosshairIntoPieces() {
        var before = 0
        press('B') { playing, frame ->
            if (frame == 0) {
                val trees = playing.treesInView()
                assertTrue(trees >= TREES_IN_VIEW, "trees ahead: $trees")
                assertEquals("bigisland.aim.crate", playing.status(), "a crate in the crosshair")
                before = playing.crates().size
            } else if (frame == BREAK_FRAMES) {
                assertEquals(before - 1, playing.crates().size, "B broke it")
                val piece = "${BigIslandTemplate.SMASHED_CRATE} piece"
                val pieces = playing.getAllChildren().count { it.name.startsWith(piece) }
                assertTrue(pieces > 1, "pieces: $pieces")
            }
        }
    }

    @Test
    fun TThrowsTheCrateInTheCrosshair_AndItLandsOnThePlateau() {
        var before = emptyList<Vector3f>()
        press('T') { playing, frame ->
            val crates = playing.crates().map { Vector3f(it.requireComponent<Transform>().translation) }
            if (frame == 0) before = crates
            if (frame == THROW_FRAMES) {
                val landed = crates.single { at -> before.none { it.distance(at) < 0.1f } }
                assertEquals(BigIslandTemplate.PLATEAU_HEIGHT, landed.y, 0.3f, "landed at $landed")
            }
        }
    }

    private fun press(key: Char, check: (Scene, Int) -> Unit) {
        val folder = createTempDirectory("skate-island-view").toFile()
        val session = emptyHeadlessEditorSession { _, _ -> }
        try {
            create(session, folder)
            val scene = session.scene(BigIslandTemplate.SCENE_NAME)
            val snapshot = ScenePlaySnapshot.capture(scene, session.engine.serializer)
            val host = session.playEngine()
            host.play(BigIslandTemplate.SCENE_NAME, snapshot) { world ->
                ScenePlayer(1f / 60f).play(world, frames = SETTLE_FRAMES + THROW_FRAMES + 1) { at ->
                    val frame = at - SETTLE_FRAMES
                    if (frame < 0) return@play
                    val keys = host.engine.inputProvider.keyListener
                    check(host.engine.sceneManager.currentScene.orFail(), frame)
                    if (frame == 0) keys.keyCallback(0L, key.code, 0, KeyAction.PRESS, 0)
                    if (frame == 4) keys.keyCallback(0L, key.code, 0, KeyAction.RELEASE, 0)
                }
            }
        } finally {
            session.close()
            folder.deleteRecursively()
        }
    }

    private fun create(session: EditorSession, folder: File) {
        val created = ProjectLifecycleOps.create.invoke(session, buildJsonObject {
            put("name", "IslandView")
            put("folder", folder.path)
            put("template", BigIslandTemplate.ID)
            put("copyEngineDefaults", false)
        })
        assertTrue(created is OpResult.Ok, "$created")
    }
}
