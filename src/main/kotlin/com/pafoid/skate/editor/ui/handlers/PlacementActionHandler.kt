package com.pafoid.skate.editor.ui.handlers

import com.pafoid.skate.editor.events.PlacementAction
import com.pafoid.skate.editor.events.PlacementResult
import com.pafoid.skate.editor.operations.EditorSession
import com.pafoid.skate.editor.operations.EntityOps
import com.pafoid.skate.editor.operations.OpResult
import com.pafoid.skate.editor.operations.Operation
import com.pafoid.skate.editor.operations.PlacementOps
import com.pafoid.skate.editor.operations.runInEditor
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService.LogLevel
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonPrimitive

/**
 * Runs the placement tools on the current scene, each as one undo step, through the `scene.array`,
 * `scene.dropToSurface` and `scene.alignAlongPath` operations the CLI and MCP run too.
 */
class PlacementActionHandler(eventSystem: EventSystem, private val session: EditorSession) {
    private val engine = session.engine
    private val strings = engine.stringManager
    private val events = eventSystem

    init {
        eventSystem.subscribe<PlacementAction.Array> { event ->
            val scene = engine.sceneManager.currentScene ?: return@subscribe
            if (event.targets.isEmpty() || event.step.count < 1) return@subscribe
            val args = PlacementOps.ArrayArgs(targets(scene, event.targets), event.step)
            val result = run(scene, PlacementOps.array, args) ?: return@subscribe
            report("placement.log.array", (result["copies"] as JsonArray).size)
        }
        eventSystem.subscribe<PlacementAction.DropToSurface> { event ->
            val scene = engine.sceneManager.currentScene ?: return@subscribe
            val result = run(scene, PlacementOps.dropToSurface, targets(scene, event.targets)) ?: return@subscribe
            report("placement.log.drop", result.getValue("moved").jsonPrimitive.int)
            val missed = result["missed"] as JsonArray
            if (missed.isNotEmpty()) {
                val names = missed.joinToString { it.jsonPrimitive.content.substringAfterLast('/') }
                report("placement.log.drop_missed", names, level = LogLevel.WARN)
            }
        }
        eventSystem.subscribe<PlacementAction.AlignAlongPath> { event ->
            val scene = engine.sceneManager.currentScene ?: return@subscribe
            val args = PlacementOps.Align(targets(scene, event.targets), event.points, event.faceAlong)
            val result = PlacementOps.alignAlongPath.runInEditor(session, args)
            if (result !is OpResult.Ok) {
                report("placement.log.path_empty", level = LogLevel.WARN)
                return@subscribe
            }
            scene.isDirty = true
            report("placement.log.path", (result.data as JsonObject).getValue("moved").jsonPrimitive.int)
        }
    }

    private fun targets(scene: Scene, objects: List<GameObject>) = EntityOps.Targets.of(scene, objects)

    /** Runs [op] in the editor; its result object, or null when it failed (the failure is logged). */
    private fun <A> run(scene: Scene, op: Operation<A>, args: A): Map<String, JsonElement>? {
        val result = op.runInEditor(session, args)
        if (result !is OpResult.Ok) {
            engine.logger.logEditor((result as OpResult.Failed).message, LogLevel.ERROR)
            return null
        }
        scene.isDirty = true
        return result.data as JsonObject
    }

    private fun report(key: String, vararg args: Any, level: LogLevel = LogLevel.INFO) {
        val message = strings.getString(key, *args)
        engine.logger.logEditor(message, level)
        events.publish(PlacementResult(message, warning = level == LogLevel.WARN))
    }
}
