package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.editor.commands.scene.ArrayStep
import com.pafoid.skate.editor.events.PlacementResult
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.PlacementOps
import com.pafoid.skate.editor.ui.actions.EditorViews
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive
import org.joml.Vector3f

/**
 * The placement tools of the Placement window and the viewport menu, on the current scene: each runs its operation
 * (`scene.array`, `scene.dropToSurface`, `scene.alignAlongPath`, as the CLI and MCP do) on [session], one undo step,
 * then logs what it did and publishes it as a [PlacementResult].
 */
class PlacementTools(private val session: EditorSession) {
    private val engine = session.engine
    private val strings = engine.stringManager

    fun array(targets: List<GameObject>, step: ArrayStep) {
        val scene = engine.sceneManager.currentScene?.takeIf { targets.isNotEmpty() && step.count >= 1 } ?: return
        val result = run(scene, PlacementOps.array, PlacementOps.ArrayArgs(targets(scene, targets), step)) ?: return
        report("placement.log.array", (result["copies"] as JsonArray).size)
    }

    fun dropToSurface(targets: List<GameObject>) {
        val scene = engine.sceneManager.currentScene ?: return
        val result = run(scene, PlacementOps.dropToSurface, targets(scene, targets)) ?: return
        report("placement.log.drop", result.getValue("moved").jsonPrimitive.int)
        val missed = result["missed"] as JsonArray
        if (missed.isNotEmpty()) {
            val names = missed.joinToString { it.jsonPrimitive.content.substringAfterLast('/') }
            report("placement.log.drop_missed", names, level = LogLevel.WARN)
        }
    }

    /** [points] are world positions, in path order. */
    fun alignAlongPath(targets: List<GameObject>, points: List<Vector3f>, faceAlong: Boolean) {
        val scene = engine.sceneManager.currentScene ?: return
        val args = PlacementOps.Align(targets(scene, targets), points, faceAlong)
        val result = session.run(PlacementOps.alignAlongPath, args)
        if (result !is OpResult.Ok) {
            report("placement.log.path_empty", level = LogLevel.WARN)
            return
        }
        scene.isDirty = true
        report("placement.log.path", (result.data as JsonObject).getValue("moved").jsonPrimitive.int)
    }

    private fun targets(scene: Scene, objects: List<GameObject>) = EntityOps.Targets.of(scene, objects)

    /** Runs [op]; its result object, or null when it failed (the session reported it). */
    private fun <A> run(scene: Scene, op: Operation<A>, args: A): Map<String, JsonElement>? {
        val result = session.run(op, args) as? OpResult.Ok ?: return null
        scene.isDirty = true
        return result.data as JsonObject
    }

    private fun report(key: String, vararg args: Any, level: LogLevel = LogLevel.INFO) {
        val message = strings.getString(key, *args)
        engine.logger.logEditor(message, level)
        engine.eventSystem.publish(PlacementResult(message, warning = level == LogLevel.WARN))
    }

    companion object {
        /** The tools on the editor's session; null without an editor. */
        val editor: PlacementTools? get() = EditorViews.session?.let(::PlacementTools)
    }
}
