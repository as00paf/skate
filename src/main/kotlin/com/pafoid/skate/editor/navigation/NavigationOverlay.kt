package com.pafoid.skate.editor.navigation

import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.assets.ai.AiProfiles
import com.pafoid.skate.engine.assets.navigation.NavAssets
import com.pafoid.skate.engine.assets.project.AssetPaths
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.DEBUG_RADIUS
import com.pafoid.skate.engine.gameplay.CharacterBodies
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.ai.AiDebugDraw
import com.pafoid.skate.engine.gameplay.ai.AiTuning
import com.pafoid.skate.engine.gameplay.navigation.NavDebugDraw
import com.pafoid.skate.engine.gameplay.navigation.NavGrid
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import kotlin.math.atan2

/**
 * The editor's navigation and AI drawing (EDT-167, GPL-74 §5), in edit mode and in Play, through the engine's own
 * debug drawing (`NavDebugDraw`, `AiDebugDraw`):
 * - with the viewport's **Navigation** toggle ([enabled]) on: every Navigation's walkable floor round the camera (its
 *   baked grid, else its saved `.nav`) and every Nav Agent's path;
 * - always, for the selected objects: a Navigation's bake box, and an Enemy AI's sight cone, hearing circle and patrol
 *   route (with, in Play, its line of sight and the last place it knew its target).
 *
 * What a component already draws itself (its own Debug Draw ticked) is not drawn twice.
 */
object NavigationOverlay {
    /** The viewport's Navigation toggle; editor view state, not saved. */
    var enabled: Boolean = false

    fun draw(scene: Scene, eye: Vector3f, selected: List<GameObject>, paths: AssetPaths?, lines: DebugLines) {
        if (enabled) {
            forEach(scene) { go ->
                go.getComponent<NavigationComponent>()?.takeIf { it.enabled && !it.debugDraw }?.let { nav ->
                    gridOf(nav, paths)?.let { NavDebugDraw.grid(it, eye, DEBUG_RADIUS, lines) }
                }
                go.getComponent<NavAgentComponent>()?.takeIf { it.enabled && !it.debugDraw }?.let { agent ->
                    val s = agent.state
                    NavDebugDraw.agent(CharacterBodies.positionOf(go), agent.radius, s.path, s.corner, s.velocity, lines)
                }
            }
        }
        selected.forEach { go ->
            go.getComponent<NavigationComponent>()?.let { bakeBox(go, it, lines) }
            go.getComponent<AiComponent>()?.takeIf { it.enabled && !it.debugDraw }?.let { ai(scene, go, it, paths, lines) }
        }
    }

    /** [nav]'s grid: the one baked in this session, else its saved `.nav`; null when neither exists. */
    fun gridOf(nav: NavigationComponent, paths: AssetPaths?): NavGrid? =
        nav.grid ?: nav.navData.takeIf { it.isNotBlank() }?.let { guid -> paths?.let { NavAssets.get(guid, it) } }

    /** The tuning [ai] plays with: its profile, except where its own values were changed. */
    fun tuningOf(ai: AiComponent, paths: AssetPaths?): AiProfile {
        val profile = ai.tuningAsset.takeIf { it.isNotBlank() }?.let { guid -> paths?.let { AiProfiles.get(guid, it) } }
        return AiTuning.resolve(profile, ai.tuning)
    }

    private fun ai(scene: Scene, go: GameObject, ai: AiComponent, paths: AssetPaths?, lines: DebugLines) {
        val tuning = tuningOf(ai, paths)
        val feet = CharacterBodies.positionOf(go)
        val eye = Vector3f(feet).add(0f, tuning.eyeHeight, 0f)
        val running = scene.isRunning
        val target = if (running) ai.target?.let { Vector3f(CharacterBodies.positionOf(it)).add(0f, CHEST_HEIGHT, 0f) } else null
        val lastKnown = if (running && ai.brain.hasLastKnown) ai.brain.lastKnown else null
        AiDebugDraw.ai(eye, yawOf(go), tuning, running && ai.seesTarget, target, lastKnown, route(scene, tuning.patrolRoute), lines)
    }

    /** The patrol points: the children of the object named [name], in order. */
    fun route(scene: Scene, name: String): List<Vector3f> {
        if (name.isBlank()) return emptyList()
        val route = scene.findFirstByName(name) ?: return emptyList()
        return route.children.mapNotNull { it.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) }
    }

    /** Heading of [go] (radians, 0 = +Z), as the AI looks. */
    fun yawOf(go: GameObject): Float {
        val forward = go.getComponent<Transform>()?.worldMatrix?.transformDirection(Vector3f(0f, 0f, 1f)) ?: return 0f
        return atan2(forward.x, forward.z)
    }

    /** The box a bake covers: [nav]'s size round [go]. */
    private fun bakeBox(go: GameObject, nav: NavigationComponent, lines: DebugLines) {
        val center = go.getComponent<Transform>()?.worldMatrix?.getTranslation(Vector3f()) ?: return
        val s = nav.bakeSettings(center)
        val (a, b) = s.min to s.max
        val corners = Array(8) { i -> Vector3f(if (i and 1 == 0) a.x else b.x, if (i and 2 == 0) a.y else b.y, if (i and 4 == 0) a.z else b.z) }
        BOX_EDGES.forEach { (i, j) -> lines.line(corners[i], corners[j], BOX) }
    }

    private fun forEach(go: GameObject, visit: (GameObject) -> Unit) {
        visit(go)
        go.children.forEach { forEach(it, visit) }
    }

    /** Height of a target's chest above its feet for the line of sight (m), as `AiSystem` aims. */
    private const val CHEST_HEIGHT = 1.26f

    private val BOX = Vector3f(0.3f, 0.75f, 0.95f)
    private val BOX_EDGES = listOf(0 to 1, 2 to 3, 4 to 5, 6 to 7, 0 to 2, 1 to 3, 4 to 6, 5 to 7, 0 to 4, 1 to 5, 2 to 6, 3 to 7)
}
