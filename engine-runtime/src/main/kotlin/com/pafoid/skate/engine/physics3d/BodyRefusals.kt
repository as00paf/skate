package com.pafoid.skate.engine.physics3d

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.CharacterBody3D
import com.pafoid.skate.engine.ecs.components.Collider3D
import java.util.IdentityHashMap

/** An object whose body cannot be built is left out instead of stopping the others, and reported once per reason. */
internal class BodyRefusals(private val report: (String) -> Unit) {
    /** [shape] is what the backend itself refused, not tried again until it changes; null for a known problem. */
    private class Refusal(val message: String, val shape: Int?)

    private val refused = IdentityHashMap<GameObject, Refusal>()

    /** Runs [build] unless there are [problems] or the backend refused the same shape before; [undo] on a refusal. */
    fun attempt(go: GameObject, problems: List<String>, undo: () -> Unit = {}, build: () -> Unit) {
        if (problems.isEmpty() && refused[go]?.shape?.equals(shapeOf(go)) == true) return
        val failure = if (problems.isEmpty()) failureOf(build) else null
        val reasons = if (failure == null) problems else listOf("the physics engine refused it (${failure.message})")
        if (reasons.isEmpty()) {
            refused.remove(go)
            return
        }
        undo()
        refuse(go, reasons, failure?.let { shapeOf(go) })
    }

    /** The next attempt on [go] is made and reported anew. */
    fun forget(go: GameObject) {
        refused.remove(go)
    }

    fun clear() = refused.clear()

    @Suppress("TooGenericExceptionCaught")
    private fun failureOf(build: () -> Unit): Exception? = try {
        build()
        null
    } catch (e: Exception) {
        e
    }

    private fun refuse(go: GameObject, problems: List<String>, shape: Int?) {
        val message = BodyProblems.message(pathOf(go), problems)
        if (refused.put(go, Refusal(message, shape))?.message != message) report(message)
    }

    private fun shapeOf(go: GameObject): Int =
        go.components.filter { it is Collider3D || it is CharacterBody3D }.hashCode() * 31 +
            WorldPose.of(go).scale.hashCode()

    private fun pathOf(go: GameObject): String =
        generateSequence(go) { it.parent }.takeWhile { it !is Scene }.map { it.name }.toList().asReversed()
            .joinToString("/")
}
