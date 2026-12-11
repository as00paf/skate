package com.pafoid.skate.editor.navigation

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.ai.AiProfile
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.AiComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavBaker
import com.pafoid.skate.engine.gameplay.navigation.NavPath
import com.pafoid.skate.engine.gameplay.navigation.NavPathStatus
import com.pafoid.skate.engine.getComponent
import org.joml.Vector3f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

/** EDT-167: the viewport's Navigation overlay and the selected objects' navigation and AI gizmos. */
class NavigationOverlayTest {
    private val scene = Scene("Arena")
    private val world = FakeNavWorld().apply { floor(3f) }
    private val nav = NavigationComponent(size = Vector3f(6f, 4f, 6f), cellSize = 0.5f)
    private val navObject = GameObject("Navigation").addComponent(Transform()).addComponent(nav)
    private val agent = NavAgentComponent()
    private val walker = GameObject("Walker").addComponent(Transform()).addComponent(agent)
    private val ai = AiComponent(tuning = AiProfile(hearing = false, patrolRoute = "Route"))
    private val guard = GameObject("Guard").addComponent(Transform()).addComponent(ai)
    private val route = GameObject("Route").addComponent(Transform())

    private val colors = mutableListOf<Vector3f>()
    private val lines = DebugLines { _, _, color -> colors += Vector3f(color) }

    init {
        listOf(navObject, walker, guard, route).forEach(scene::addChild)
        listOf(Vector3f(1f, 0f, 0f), Vector3f(1f, 0f, 2f), Vector3f(-1f, 0f, 2f)).forEach { p ->
            route.addChild(GameObject("Point").addComponent(Transform().apply { translation.set(p); worldMatrix.translation(p) }))
        }
        nav.grid = NavBaker.bake(nav.bakeSettings(Vector3f()), world, world.isStatic)
        agent.state.path = NavPath(listOf(Vector3f(0f, 0f, 0f), Vector3f(2f, 0f, 2f)), NavPathStatus.COMPLETE)
    }

    @AfterEach
    fun tearDown() {
        NavigationOverlay.enabled = false
    }

    private fun draw(selected: List<GameObject> = emptyList()): Int {
        colors.clear()
        NavigationOverlay.draw(scene, Vector3f(), selected, null, lines)
        return colors.size
    }

    @Test
    fun Off_DrawsNothing_UnlessSomethingIsSelected() {
        assertEquals(0, draw())
        assertEquals(12, draw(listOf(navObject)), "the bake box of a selected Navigation")
    }

    @Test
    fun On_DrawsTheGridAndTheAgentsPaths_NotTwiceWhatAComponentDrawsItself() {
        NavigationOverlay.enabled = true
        val both = draw()
        assertTrue(both > 0)
        nav.debugDraw = true
        val agentOnly = draw()
        assertTrue(agentOnly in 1 until both, "the Navigation draws its own grid: $agentOnly of $both")
        agent.debugDraw = true
        assertEquals(0, draw())
    }

    @Test
    fun SelectedAi_DrawsItsSightConeAndPatrolRoute_InEditMode() {
        val count = draw(listOf(guard))
        // Cone: 2 edges and an 8-segment arc; route: 2 legs, a closing one, and a 3-line cross per point; no hearing.
        assertEquals(2 + 8 + 3 + 3 * 3, count)
        ai.debugDraw = true
        assertEquals(0, draw(listOf(guard)), "it draws itself")
    }

    @Test
    fun Helpers_RouteYawAndTuning() {
        assertEquals(3, NavigationOverlay.route(scene, "Route").size)
        assertEquals(emptyList<Vector3f>(), NavigationOverlay.route(scene, ""))
        assertEquals(emptyList<Vector3f>(), NavigationOverlay.route(scene, "Missing"))
        guard.getComponent<Transform>()!!.worldMatrix.rotationY((PI / 2).toFloat())
        assertEquals((PI / 2).toFloat(), NavigationOverlay.yawOf(guard), 1e-4f)
        assertEquals(ai.tuning, NavigationOverlay.tuningOf(ai, null), "no profile: its own values")
    }
}
