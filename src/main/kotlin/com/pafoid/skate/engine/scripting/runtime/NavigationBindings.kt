package com.pafoid.skate.engine.scripting.runtime

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.events.AiStateChanged
import com.pafoid.skate.engine.events.AiTargetSpotted
import com.pafoid.skate.engine.events.GameplayEvent
import com.pafoid.skate.engine.gameplay.ai.AiState
import com.pafoid.skate.engine.gameplay.navigation.NavPath
import com.pafoid.skate.engine.gameplay.navigation.NavPathStatus
import com.pafoid.skate.engine.gameplay.navigation.NavigationData
import com.pafoid.skate.engine.getAllChildren
import com.pafoid.skate.engine.scripting.api.NoScriptNavigation
import com.pafoid.skate.engine.scripting.api.ScriptAi
import com.pafoid.skate.engine.scripting.api.ScriptAiEvents
import com.pafoid.skate.engine.scripting.api.ScriptAiStateChange
import com.pafoid.skate.engine.scripting.api.ScriptAiTargetSpotted
import com.pafoid.skate.engine.scripting.api.ScriptEntity
import com.pafoid.skate.engine.scripting.api.ScriptNavAgent
import com.pafoid.skate.engine.scripting.api.ScriptNavPath
import com.pafoid.skate.engine.scripting.api.ScriptNavigation
import org.joml.Vector3f

/**
 * [ScriptNavigation] over the scene's baked grids (GPL-74): [navigationAt] is the grid under a point
 * (`NavigationSystem.navigationAt`), null when the scene has none. A path is searched at once, outside the agents'
 * per-frame budget. NaN or infinite input finds nothing without searching.
 */
class SceneScriptNavigation(private val navigationAt: (Vector3f) -> NavigationData?) : ScriptNavigation {
    override fun findPath(from: Vector3f, to: Vector3f): ScriptNavPath {
        if (!from.isFinite() || !to.isFinite()) return NoScriptNavigation.findPath(from, to)
        val grid = navigationAt(from) ?: return NoScriptNavigation.findPath(from, to)
        return NavPathFacade(grid.findPath(Vector3f(from), Vector3f(to)))
    }

    override fun nearestWalkable(position: Vector3f, maxDistance: Float): Vector3f? {
        if (!position.isFinite() || !maxDistance.isFinite()) return null
        return navigationAt(position)?.nearestWalkable(Vector3f(position), maxDistance.coerceAtLeast(0f))
    }

    override fun isWalkable(position: Vector3f): Boolean =
        position.isFinite() && navigationAt(position)?.isWalkable(Vector3f(position)) == true
}

private class NavPathFacade(path: NavPath) : ScriptNavPath {
    override val points: List<Vector3f> = path.points.map(::Vector3f)
    override val status: String = path.status.name
    override val complete: Boolean = path.status == NavPathStatus.COMPLETE
    override val length: Float = path.length
}

/** The scene object [go] belongs to: the top of its parents. */
private fun rootOf(go: GameObject): GameObject = generateSequence(go) { it.parent }.last()

/** The object named [name] in [go]'s scene; null for a blank name or none. */
private fun named(go: GameObject, name: String): GameObject? =
    name.takeIf { it.isNotBlank() }?.let { n -> rootOf(go).getAllChildren().firstOrNull { it.name == n } }

internal class NavAgentFacade(
    private val agent: NavAgentComponent,
    private val go: GameObject,
    private val env: ScriptFacadeEnv,
) : ScriptNavAgent {
    override var destination: Vector3f?
        get() = if (agent.state.hasDestination && agent.targetName.isBlank()) Vector3f(agent.state.destination) else null
        set(value) {
            if (value == null) stop() else setDestination(value, agent.run)
        }

    override var target: ScriptEntity?
        get() = named(go, agent.targetName)?.let { ScriptEntityImpl(it, env) }
        set(value) {
            val name = value?.name.orEmpty()
            if (name.isBlank()) return stop()
            agent.targetName = name
        }

    override var run: Boolean
        get() = agent.run
        set(value) { agent.run = value }

    override var speed: Float
        get() = agent.speed
        set(value) { if (value.isFinite()) agent.speed = value.coerceAtLeast(0f) }

    override val remainingDistance: Float get() = agent.remainingDistance
    override val status: String get() = agent.status.name
    override val arrived: Boolean get() = agent.arrived

    override fun setDestination(position: Vector3f, run: Boolean): Boolean {
        if (!position.isFinite()) return false
        agent.targetName = ""
        agent.setDestination(Vector3f(position), run)
        return true
    }

    override fun stop() {
        agent.targetName = ""
        agent.stop()
    }
}

internal class AiFacade(private val ai: AiComponent, private val env: ScriptFacadeEnv) : ScriptAi {
    override val state: String get() = ai.state.name
    override val stateTime: Float get() = ai.stateTime
    override val target: ScriptEntity? get() = ai.target?.let { ScriptEntityImpl(it, env) }
    override val seesTarget: Boolean get() = ai.seesTarget
    override val lastKnownPosition: Vector3f get() = Vector3f(ai.lastKnownPosition)

    override var faction: String
        get() = ai.faction
        set(value) { ai.faction = value }

    override fun alert(target: ScriptEntity): Boolean {
        val go = (target as? ScriptEntityImpl)?.gameObject ?: return false
        ai.alert(go)
        return true
    }

    override fun forceState(state: String): Boolean {
        val wanted = AiState.entries.firstOrNull { it.name.equals(state.trim(), ignoreCase = true) } ?: return false
        if (wanted == AiState.DEAD) return false
        ai.forceState(wanted)
        return true
    }
}

private class AiStateChange(override val entity: ScriptEntity, override val from: String, override val to: String) : ScriptAiStateChange

private class AiTargetSpottedPayload(override val entity: ScriptEntity, override val target: ScriptEntity) : ScriptAiTargetSpotted

/** The script event name and payload of an engine event scripts receive ([ScriptAiEvents]); null for any other. */
internal fun scriptEventOf(event: GameplayEvent, env: ScriptFacadeEnv): Pair<String, Any>? = when (event) {
    is AiStateChanged -> ScriptAiEvents.STATE_CHANGED to
        AiStateChange(ScriptEntityImpl(event.ai, env), event.from.name, event.to.name)
    is AiTargetSpotted -> ScriptAiEvents.TARGET_SPOTTED to
        AiTargetSpottedPayload(ScriptEntityImpl(event.ai, env), ScriptEntityImpl(event.target, env))
    else -> null
}
