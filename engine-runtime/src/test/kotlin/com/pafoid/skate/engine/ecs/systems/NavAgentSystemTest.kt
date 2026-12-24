package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InputSource
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.LocomotionComponent
import com.pafoid.skate.engine.ecs.components.NavAgentComponent
import com.pafoid.skate.engine.ecs.components.NavAgentMode
import com.pafoid.skate.engine.ecs.components.NavigationComponent
import com.pafoid.skate.engine.ecs.components.StatsComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.DebugLines
import com.pafoid.skate.engine.gameplay.navigation.FakeNavWorld
import com.pafoid.skate.engine.gameplay.navigation.NavAgentStatus
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class NavAgentSystemTest {

    private val dt = 1f / 30f
    private val world = FakeNavWorld().apply { floor(6f) }
    private val scene = Scene("agents")
    private val navigation = NavigationSystem { world }
    private var lines = 0
    private val agents = NavAgentSystem(navigation, DebugLines { _, _, _ -> lines++ })
    private val navObject = GameObject("Navigation").addComponent(Transform())
        .addComponent(NavigationComponent(size = Vector3f(12f, 6f, 12f)))

    private fun agent(name: String, at: Vector3f, mode: NavAgentMode = NavAgentMode.KINEMATIC, priority: Int = 50) =
        GameObject(name).addComponent(Transform(Vector3f(at)))
            .addComponent(NavAgentComponent(mode = mode, speed = 2f, radius = 0.3f, stoppingDistance = 0.2f, avoidancePriority = priority))
            .also { scene.addChild(it) }

    private val GameObject.nav get() = requireComponent<NavAgentComponent>()
    private val GameObject.at get() = requireComponent<Transform>().translation

    private fun start() {
        scene.addChild(navObject)
        navigation.init(scene)
        agents.init(scene)
        scene.isRunning = true
    }

    private fun frame() {
        navigation.update(dt)
        agents.update(dt)
    }

    private fun run(seconds: Float, vararg movers: GameObject): Float {
        var closest = Float.MAX_VALUE
        repeat((seconds / dt).toInt()) {
            if (movers.all { it.nav.arrived }) return closest
            frame()
            val grid = navObject.requireComponent<NavigationComponent>().grid.orFail()
            movers.forEach { assertTrue(grid.isWalkable(it.at), "${it.name} stays on the walkable floor: ${it.at}") }
            for (i in movers.indices) for (j in i + 1 until movers.size) closest = minOf(closest, movers[i].at.distance(movers[j].at))
        }
        return closest
    }

    @Test
    fun AnAgent_ReachesAGoalRoundAWall() {
        world.box(-0.25f, 0f, -6f, 0.25f, 2f, 3f)
        val walker = agent("Walker", Vector3f(-3f, 0f, 0f))
        start()
        walker.nav.setDestination(Vector3f(3f, 0f, 0f))
        var maxZ = 0f
        repeat((15f / dt).toInt()) {
            if (walker.nav.arrived) return@repeat
            frame()
            maxZ = maxOf(maxZ, walker.at.z)
        }
        assertEquals(NavAgentStatus.ARRIVED, walker.nav.status)
        assertTrue(walker.at.distance(Vector3f(3f, 0f, 0f)) <= 0.25f, "${walker.at}")
        assertTrue(maxZ > 3f, "went round the wall's end: max z $maxZ")
        assertTrue(lines == 0, "nothing drawn with debug drawing off")
    }

    @Test
    fun TwoAgents_PassHeadOn_WithoutTouching() {
        val a = agent("A", Vector3f(-4f, 0f, 0f))
        val b = agent("B", Vector3f(4f, 0f, 0f))
        start()
        a.nav.setDestination(Vector3f(4f, 0f, 0f))
        b.nav.setDestination(Vector3f(-4f, 0f, 0f))
        val closest = run(20f, a, b)
        assertTrue(closest >= 0.6f, "never touching (0.6 m of bodies): $closest")
        assertTrue(a.nav.arrived && b.nav.arrived, "${a.at} ${b.at}")
    }

    @Test
    fun ACharacterAgent_WithAMoveSpeedStat_PassesASlowerOneAhead_WithoutTouching() {
        fun walker(name: String, x: Float) = agent(name, Vector3f(x, 0f, 0f), mode = NavAgentMode.CHARACTER)
            .addComponent(InputStateComponent(source = InputSource.AI)).addComponent(LocomotionComponent())
        val fast = walker("Fast", -5f).addComponent(StatsComponent(mutableListOf("moveSpeed=1.5")))
        val slow = walker("Slow", -3f)
        start()
        fast.nav.setDestination(Vector3f(5f, 0f, 0f))
        slow.nav.setDestination(Vector3f(2f, 0f, 0f))
        var closest = Float.MAX_VALUE
        repeat((10f / dt).toInt()) {
            frame()
            for ((walker, factor) in listOf(fast to 1.5f, slow to 1f)) {
                val move = walker.requireComponent<InputStateComponent>().moveDirection
                val step = walker.requireComponent<LocomotionComponent>().walkSpeed * factor * dt
                walker.at.add(move.x * step, 0f, move.y * step)
            }
            closest = minOf(closest, fast.at.distance(slow.at))
        }
        assertTrue(closest >= 0.6f, "never touching (0.6 m of bodies): $closest")
        assertTrue(fast.nav.arrived && slow.nav.arrived, "${fast.at} ${slow.at}")
    }

    @Test
    fun TwoAgents_PassEachOtherInADoorway() {
        world.box(-0.25f, 0f, -6f, 0.25f, 2f, -1.2f)
        world.box(-0.25f, 0f, 1.2f, 0.25f, 2f, 6f)
        val a = agent("A", Vector3f(-4f, 0f, 0.2f))
        val b = agent("B", Vector3f(4f, 0f, -0.2f))
        start()
        a.nav.setDestination(Vector3f(4f, 0f, 0.2f))
        b.nav.setDestination(Vector3f(-4f, 0f, -0.2f))
        val closest = run(25f, a, b)
        assertTrue(closest >= 0.6f, "never touching in the 2.4 m doorway: $closest")
        assertTrue(a.nav.arrived && b.nav.arrived, "${a.at} ${b.at}")
    }

    @Test
    fun Statuses_Idle_NoNavigation_Unreachable() {
        world.box(1f, 0f, -2f, 1.2f, 2f, 2f)
        world.box(4.8f, 0f, -2f, 5f, 2f, 2f)
        world.box(1f, 0f, -2.2f, 5f, 2f, -2f)
        world.box(1f, 0f, 2f, 5f, 2f, 2.2f)
        val walker = agent("Walker", Vector3f(-3f, 0f, 0f))
        val lost = agent("Lost", Vector3f(20f, 0f, 20f))
        start()
        frame()
        assertEquals(NavAgentStatus.IDLE, walker.nav.status)
        lost.nav.setDestination(Vector3f())
        walker.nav.setDestination(Vector3f(2f, 0f, 0f))
        run(15f, walker)
        assertEquals(NavAgentStatus.UNREACHABLE, walker.nav.status, "the goal is walled in: ${walker.at}")
        assertTrue(walker.at.x < 1f, "at the room's nearest side: ${walker.at}")
        walker.nav.stop()
        frame()
        assertEquals(NavAgentStatus.IDLE, walker.nav.status)
        assertEquals(NavAgentStatus.NO_NAVIGATION, lost.nav.status, "off the baked area")
    }

    @Test
    fun ARunningAgent_GoesDownSteepStairs() {
        repeat(8) { world.box(-4f + 0.5f * it, 0f, -2f, -3.5f + 0.5f * it, 2f - 0.25f * it, 2f) }
        val runner = agent("Runner", Vector3f(-3.75f, 2f, 0f))
        runner.nav.speed = 8f
        start()
        runner.nav.setDestination(Vector3f(3f, 0f, 0f))
        run(4f, runner)
        assertEquals(NavAgentStatus.ARRIVED, runner.nav.status, "${runner.at}")
    }

    @Test
    fun AnAgent_WithNoFloorInReach_IsUnreachable_UntilItLands() {
        val flyer = agent("Flyer", Vector3f(0f, 2.9f, 0f))
        start()
        flyer.nav.setDestination(Vector3f(3f, 0f, 0f))
        frame()
        frame()
        assertEquals(NavAgentStatus.UNREACHABLE, flyer.nav.status)
        flyer.at.y = 0f
        run(6f, flyer)
        assertEquals(NavAgentStatus.ARRIVED, flyer.nav.status, "landed, it goes on: ${flyer.at}")
    }

    @Test
    fun ACharacterAgent_DrivesItsAiInput_TowardTheTarget_ButNotAPlayersInput() {
        val target = GameObject("Player").addComponent(Transform(Vector3f(3f, 0f, 0f))).also { scene.addChild(it) }
        val guard = agent("Guard", Vector3f(-3f, 0f, 0f), mode = NavAgentMode.CHARACTER)
            .addComponent(InputStateComponent(source = InputSource.AI)).addComponent(LocomotionComponent())
        guard.nav.targetName = "Player"
        start()
        repeat(3) { frame() }
        val input = guard.requireComponent<InputStateComponent>()
        assertEquals(NavAgentStatus.MOVING, guard.nav.status)
        assertTrue(input.worldMove)
        assertTrue(input.moveDirection.x > 0.9f, "toward +X in world axes: ${input.moveDirection}")
        assertFalse(input.sprintPressed)

        guard.nav.run = true
        frame()
        assertTrue(input.sprintPressed, "runs")

        input.source = InputSource.LOCAL
        input.moveDirection.set(0f, 0f)
        frame()
        assertEquals(0f, input.moveDirection.x, "a player-controlled character ignores its agent")
    }

    @Test
    fun DebugDraw_OutlinesTheFloorAndTheAgentsPath() {
        val walker = agent("Walker", Vector3f(-3f, 0f, 0f))
        walker.nav.debugDraw = true
        navObject.requireComponent<NavigationComponent>().debugDraw = true
        start()
        walker.nav.setDestination(Vector3f(3f, 0f, 3f))
        repeat(3) { frame() }
        assertTrue(lines > 100, "the floor's outline and the agent: $lines lines")
    }
}
