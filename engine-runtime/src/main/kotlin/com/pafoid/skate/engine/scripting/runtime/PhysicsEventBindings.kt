package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.DestructibleComponent
import com.pafoid.skate.engine.events.Collision
import com.pafoid.skate.engine.events.CollisionEnded
import com.pafoid.skate.engine.events.Fractured
import com.pafoid.skate.engine.events.PhysicsEvent
import com.pafoid.skate.engine.events.TriggerEntered
import com.pafoid.skate.engine.events.TriggerExited
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.scripting.api.Script
import com.pafoid.skate.engine.scripting.api.ScriptBreak
import com.pafoid.skate.engine.scripting.api.ScriptCollision
import com.pafoid.skate.engine.scripting.api.ScriptContact
import com.pafoid.skate.engine.scripting.api.ScriptContext
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptPhysicsEvents
import com.pafoid.skate.engine.scripting.api.ScriptPhysicsEvents.TRIGGER_ENTERED
import com.pafoid.skate.engine.scripting.api.ScriptPhysicsEvents.TRIGGER_EXITED
import org.joml.Vector3f
import kotlin.reflect.KClass

/** A lifecycle callback for the scripts on [target]. */
internal class EntityCall(val target: GameObject, val invoke: (Script, ScriptContext) -> Unit)

/** A physics event as scripts see it: the `ctx.events` [name] and [payload], and the entity scripts' [calls]. */
internal class ScriptPhysicsEvent(val name: String, val payload: Any, val calls: List<EntityCall>)

/** The [PhysicsEvent]s scripts receive ([ScriptPhysicsEvents]); the backends' pooled vectors are copied. */
object PhysicsEventBindings {
    val types: List<KClass<out PhysicsEvent>> =
        listOf(
            Collision::class, CollisionEnded::class, TriggerEntered::class, TriggerExited::class, Fractured::class,
        )

    /** The script event name and payload of [event]; null for a physics event scripts do not receive. */
    fun scriptEventOf(event: PhysicsEvent, env: ScriptFacadeEnv): Pair<String, Any>? =
        scriptPhysicsEventOf(event, env)?.let { it.name to it.payload }

    internal fun scriptPhysicsEventOf(event: PhysicsEvent, env: ScriptFacadeEnv): ScriptPhysicsEvent? {
        fun entity(go: GameObject) = ScriptEntityImpl(go, env)
        return when (event) {
            is Collision -> {
                val hit = CollisionPayload(
                    entity(event.self), entity(event.other),
                    Vector3f(event.contactPoint), Vector3f(event.normal), event.impulse,
                )
                val call = EntityCall(event.self) { s, ctx -> s.onCollisionEnter(ctx, hit) }
                ScriptPhysicsEvent(ScriptPhysicsEvents.COLLISION, hit, listOf(call))
            }
            is CollisionEnded -> {
                val other = entity(event.other)
                val call = EntityCall(event.self) { s, ctx -> s.onCollisionExit(ctx, other) }
                val payload = ContactPayload(entity(event.self), other)
                ScriptPhysicsEvent(ScriptPhysicsEvents.COLLISION_ENDED, payload, listOf(call))
            }
            is TriggerEntered ->
                trigger(TRIGGER_ENTERED, entity(event.trigger), entity(event.other), Script::onTriggerEnter)
            is TriggerExited ->
                trigger(TRIGGER_EXITED, entity(event.trigger), entity(event.other), Script::onTriggerExit)
            is Fractured -> if (isDebris(event.target)) {
                null
            } else {
                ScriptPhysicsEvent(ScriptPhysicsEvents.BROKEN, breakOf(event, env), emptyList())
            }
            else -> null
        }
    }

    private fun isDebris(target: GameObject) = (target.getComponent<DestructibleComponent>()?.fractureDepth ?: 0) > 0

    private fun breakOf(event: Fractured, env: ScriptFacadeEnv) = BreakPayload(
        ScriptEntityImpl(event.target, env), event.attacker?.let { ScriptEntityImpl(it, env) },
        Vector3f(event.point), event.impulse, event.surface,
    )

    /** The trigger's scripts hear about the body, and the body's scripts about the trigger. */
    private fun trigger(
        name: String,
        trigger: ScriptEntityImpl,
        other: ScriptEntityImpl,
        call: (Script, ScriptContext, ScriptEntity) -> Unit,
    ) = ScriptPhysicsEvent(
        name, ContactPayload(trigger, other),
        listOf(
            EntityCall(trigger.gameObject) { s, ctx -> call(s, ctx, other) },
            EntityCall(other.gameObject) { s, ctx -> call(s, ctx, trigger) },
        ),
    )
}

private class CollisionPayload(
    override val self: ScriptEntity,
    override val other: ScriptEntity,
    private val contactPoint: Vector3f,
    private val contactNormal: Vector3f,
    override val impulse: Float,
) : ScriptCollision {
    override val point: Vector3f get() = Vector3f(contactPoint)
    override val normal: Vector3f get() = Vector3f(contactNormal)
}

private class BreakPayload(
    override val target: ScriptEntity,
    override val attacker: ScriptEntity?,
    private val breakPoint: Vector3f,
    override val impulse: Float,
    override val surface: String,
) : ScriptBreak {
    override val point: Vector3f get() = Vector3f(breakPoint)
}

private class ContactPayload(override val self: ScriptEntity, override val other: ScriptEntity) : ScriptContact
