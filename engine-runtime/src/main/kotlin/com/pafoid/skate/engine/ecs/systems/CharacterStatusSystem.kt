package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.GroundStateComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.TraversalComponent
import com.pafoid.skate.engine.events.CharacterGroundedChanged
import com.pafoid.skate.engine.events.CharacterMoveRefused
import com.pafoid.skate.engine.events.CharacterPostureChanged
import com.pafoid.skate.engine.events.CharacterSwimChanged
import com.pafoid.skate.engine.events.CharacterTraversalChanged
import com.pafoid.skate.engine.gameplay.CharacterStatus
import com.pafoid.skate.engine.gameplay.traversal.MoveRefusal
import com.pafoid.skate.engine.getComponent
import java.util.WeakHashMap
import kotlin.reflect.KClass

/** Publishes each change of a character's [CharacterStatus] once, and each move it was refused. */
class CharacterStatusSystem(private val events: EventSystem) : System() {

    override val runsAfter: List<KClass<out System>> get() =
        listOf(TraversalSystem::class, SwimSystem::class, LocomotionSystem::class)

    private class Seen(var status: CharacterStatus) {
        var refusal: MoveRefusal? = null
        var seconds = 0f
        var stood = false
    }

    private val seen = WeakHashMap<GameObject, Seen>()
    private val characters =
        query(PlayerController::class, GroundStateComponent::class, nesting = Nesting.OUTERMOST)

    override fun init(scene: Scene) {
        super.init(scene)
        seen.clear()
    }

    override fun update(dt: Float) {
        characters.forEach { go ->
            val now = CharacterStatus.of(go) ?: return@forEach
            val last = seen.getOrPut(go) { Seen(now) }
            last.seconds += dt
            last.stood = last.stood || last.status.grounded || last.seconds >= PLACING_SECONDS
            val before = last.status
            last.status = now
            publishChanges(go, before, now, placed = last.stood)
            publishRefusal(go, last, go.getComponent<TraversalComponent>()?.refusal)
        }
    }

    private fun publishChanges(go: GameObject, before: CharacterStatus, now: CharacterStatus, placed: Boolean) {
        if (now.traversal != before.traversal) {
            events.publish(CharacterTraversalChanged(go, before.traversal, now.traversal))
        }
        if (now.posture != before.posture) events.publish(CharacterPostureChanged(go, before.posture, now.posture))
        if (now.swim != before.swim) events.publish(CharacterSwimChanged(go, before.swim, now.swim))
        if (placed && now.grounded != before.grounded) events.publish(CharacterGroundedChanged(go, now.grounded))
    }

    /** A press is told each time; a move that starts by itself is tried every frame, so only a new refusal is told. */
    private fun publishRefusal(go: GameObject, last: Seen, refusal: MoveRefusal?) {
        val before = last.refusal
        last.refusal = refusal
        if (refusal == null || refusal === before) return
        val repeats = refusal.move == before?.move && refusal.reason == before.reason
        if (refusal.pressed || !repeats) events.publish(CharacterMoveRefused(go, refusal.move, refusal.reason))
    }

    private companion object {
        /** The first ground a new character finds within this time is where the scene put it, not a landing. */
        const val PLACING_SECONDS = 0.5f
    }
}
