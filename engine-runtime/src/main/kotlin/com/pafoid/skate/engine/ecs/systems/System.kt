package com.pafoid.skate.engine.ecs.systems

import com.pafoid.skate.engine.ecs.ComponentQuery
import com.pafoid.skate.engine.ecs.Nesting
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.random.RandomService
import com.pafoid.skate.engine.ecs.random.RandomStream
import kotlin.reflect.KClass

abstract class System {
    /**
     * The frame phase this system runs in. Within a phase, [runsAfter] and [runsBefore] order systems, and
     * registration order breaks ties ([SystemOrdering]).
     */
    open val phase: SystemPhase get() = SystemPhase.UPDATE

    open val runsAfter: List<KClass<out System>> get() = emptyList()

    open val runsBefore: List<KClass<out System>> get() = emptyList()

    /**
     * True for systems that keep updating while the game is paused ([SystemManager.paused]): input, UI, audio and
     * derived state such as transforms and the camera. Simulation (physics, animation, scripts, particles) freezes.
     */
    open val runsWhilePaused: Boolean get() = false

    /**
     * True for systems that also update while the loaded scene is not in Play (the editor's edit mode), like Unity's
     * `[ExecuteAlways]` or Godot's `@tool`: transforms, rendering prep, animation preview, terrain, physics debug.
     * The default, false, is a play-only system: [SystemManager] skips its update, fixed and render calls in edit
     * mode. With no scene loaded every system runs.
     */
    open val runsInEditMode: Boolean get() = false

    /**
     * True for systems that keep running in replay mode (a [Scene.replay] is set): the
     * replay player, derived state, the camera, UI and rendering. Physics, gameplay and scripts are paused then, even
     * while the game is paused. Defaults to [runsWhilePaused] or the render phase.
     */
    open val runsInReplay: Boolean get() = runsWhilePaused || phase == SystemPhase.RENDER

    /** Progress between the last two fixed steps in [0, 1]; set by [SystemManager] before the variable-rate phases. */
    var fixedStepAlpha = 0f
        internal set

    /** Seconds per fixed step ([SystemManager.fixedTimeStep]); set by [SystemManager]. */
    var fixedTimeStep = DEFAULT_FIXED_TIME_STEP
        internal set

    var enabled = true
    private val queries = mutableListOf<ComponentQuery>()

    open val displayName: String get() = javaClass.simpleName

    /** Set by [SystemManager.addSystem]; a system that was never added uses its own service with the default seed. */
    internal var randomService: RandomService? = null
        set(value) {
            field = value
            cachedStream = null
        }
    private var cachedStream: RandomStream? = null

    /** Name of this system's [random] stream; override to share a stream or keep it stable after a rename. */
    open val randomStreamName: String get() = "system." + (javaClass.simpleName.ifEmpty { javaClass.name })

    /** Its values do not change when other systems draw more or less. */
    protected val random: RandomStream
        get() = cachedStream ?: (randomService ?: RandomService().also { randomService = it })
            .stream(randomStreamName).also { cachedStream = it }

    var scene: Scene = Scene()

    open fun init(scene: Scene) {
        this.scene = scene
    }

    open fun start() {}

    open fun update(dt: Float) {}

    /** Called with a constant step; only invoked for [SystemPhase.FIXED_UPDATE] systems. */
    open fun fixedUpdate(fixedDt: Float) {}

    open fun render(alpha: Float) {}

    open fun destroy() {
        invalidateCache()
    }

    /** Results refresh automatically when components or children are added or removed. */
    protected fun query(
        vararg required: KClass<*>,
        topLevelOnly: Boolean = false,
        includeDisabled: Boolean = false,
        nesting: Nesting = Nesting.ALL,
    ): ComponentQuery =
        ComponentQuery({ scene }, required.toList(), topLevelOnly, includeDisabled, nesting = nesting)
            .also { queries.add(it) }

    /** Live entities its queries match: 0 for a system with nothing to act on in the loaded scene. */
    internal fun matchedEntities(): Int = queries.sumOf { it.entities.size }

    open fun invalidateCache() {
        queries.forEach { it.invalidate() }
    }
}
