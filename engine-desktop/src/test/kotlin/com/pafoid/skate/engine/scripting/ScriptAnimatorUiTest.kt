package com.pafoid.skate.engine.scripting

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.animation.graph.AnimationControllerAsset
import com.pafoid.skate.engine.animation.graph.AnimationStateMachine
import com.pafoid.skate.engine.animation.graph.StateDef
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.Animator
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.systems.ScriptingSystem
import com.pafoid.skate.engine.events.AnimationEvent
import com.pafoid.skate.engine.scripting.api.ScriptAnimator
import com.pafoid.skate.engine.scripting.api.getComponent
import com.pafoid.skate.engine.scripting.host.KotlinScriptHost
import com.pafoid.skate.engine.scripting.host.LuaScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHost
import com.pafoid.skate.engine.scripting.host.ScriptHostRegistry
import com.pafoid.skate.engine.scripting.host.TypeScriptHost
import com.pafoid.skate.engine.scripting.runtime.ScriptEntityImpl
import com.pafoid.skate.engine.scripting.runtime.ScriptErrorEvent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiScaleMode
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.testing.orFail
import java.util.concurrent.Executor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Scripts set Animator parameters and receive animation events, UI clicks and focus changes, in every host. */
class ScriptAnimatorUiTest {

    private fun controlled(): Animator = Animator().also {
        it.stateMachine = AnimationStateMachine(AnimationControllerAsset("hero", "Idle", listOf(StateDef("Idle", ""), StateDef("Run", ""))), emptyMap(), 1)
    }

    /** A Hero with a controller, a PlayButton, and the Director running the script under test. */
    private class Game(path: String, source: String, host: ScriptHost, animator: Animator) {
        val events = EventSystem()
        val logger = LoggerService()
        val scene = Scene("menu")
        val errors = ArrayList<ScriptErrorEvent>()
        val hero = GameObject("Hero").addComponent(Transform()).addComponent(animator)
        val button = GameObject("PlayButton").addComponent(Transform())
        val scripting = ScriptingSystem(
            logger, events,
            compileExecutor = Executor(Runnable::run),
            readBytes = { if (it == path) source.toByteArray() else null },
            hosts = ScriptHostRegistry().apply { register(host) },
        )

        init {
            events.subscribe<ScriptErrorEvent> { errors += it }
            scene.addChild(hero)
            scene.addChild(button)
            scene.addChild(GameObject("Director").addComponent(Transform()).addComponent(ScriptComponent(path)))
            scripting.init(scene)
            scene.isRunning = true
        }

        fun frame() = scripting.update(1f / 60f)

        fun said(): List<String> = logger.logs.map { it.message.substringAfter("] ") }
    }

    /** Frame 1 sets the parameters; the engine then sends one event of each kind; frame 2 delivers them. */
    private fun play(path: String, source: String, host: ScriptHost) {
        val animator = controlled()
        val game = Game(path, source, host, animator)
        game.frame()
        game.events.publish(AnimationEvent(game.hero, "footstep", "Run"))
        game.scripting.uiClicked(game.button)
        game.scripting.uiFocusChanged(null, game.button)
        game.scripting.uiFocusChanged(game.button, game.button)
        game.frame()

        assertEquals(emptyList(), game.errors.map { it.error })
        assertEquals(
            listOf("animator true Idle true true true true true", "anim Hero footstep Run", "click PlayButton", "focus none PlayButton"),
            game.said(),
        )
        val params = animator.parameters.orFail()
        assertEquals(0.3f, params.getFloat("speed"))
        assertTrue(params.getBool("crouch"))
        assertTrue(params.hasTrigger("jump"))
    }

    @Test
    fun KotlinScript_SetsAnimatorParameters_AndReceivesAnimationAndUiEvents() =
        play("Assets/Scripts/Director.kts", KOTLIN, KotlinScriptHost())

    @Test
    fun LuaScript_SetsAnimatorParameters_AndReceivesAnimationAndUiEvents() =
        play("Assets/Scripts/Director.lua", LUA, LuaScriptHost())

    @Test
    fun TypeScript_SetsAnimatorParameters_AndReceivesAnimationAndUiEvents() {
        val host = TypeScriptHost()
        try {
            play("Assets/Scripts/Director.ts", TYPESCRIPT, host)
        } finally {
            host.close()
        }
    }

    /**
     * Real buttons: UiInputSystem publishes UiButtonClicked / UiFocusChanged on the engine EventSystem, and the
     * ScriptingSystem forwards them to `ui.clicked` / `ui.focus_changed` (Tab + confirm on Play, then a pointer click on Quit).
     */
    private fun realButtons(path: String, source: String, host: ScriptHost) {
        val game = Game(path, source, host, controlled())
        val screen = UiScreenSize(1000, 500)
        val canvas = GameObject("Menu").addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
        fun button(name: String, y: Float) = GameObject(name)
            .addComponent(UIElementComponent().placed(0f, 0f, 100f, y, 200f, 100f))
            .addComponent(UIButtonComponent())
            .also { canvas.addChild(it) }
        button("PlayButton", 50f)
        button("QuitButton", 250f)
        game.scene.addChild(canvas)
        UiLayoutSystem(screen = { screen }).layoutCanvas(canvas, screen)
        val ui = UiInputSystem { UiInputFrame() }.also { it.events = game.events }
        game.frame()

        ui.process(listOf(canvas), UiInputFrame(next = true))
        ui.process(listOf(canvas), UiInputFrame(confirm = true))
        ui.process(listOf(canvas), UiInputFrame(150f, 300f, pointerDown = true, pointerPressed = true))
        ui.process(listOf(canvas), UiInputFrame(150f, 300f, pointerReleased = true))
        game.frame()

        assertEquals(emptyList(), game.errors.map { it.error })
        assertEquals(
            listOf("focus none PlayButton", "click PlayButton", "focus PlayButton QuitButton", "click QuitButton"),
            game.said().drop(1),
        )
    }

    @Test
    fun KotlinScript_ReceivesClickAndFocus_FromRealButtons() =
        realButtons("Assets/Scripts/Director.kts", KOTLIN, KotlinScriptHost())

    @Test
    fun LuaScript_ReceivesClickAndFocus_FromRealButtons() =
        realButtons("Assets/Scripts/Director.lua", LUA, LuaScriptHost())

    @Test
    fun AnimatorFacade_WithoutAController_RefusesParameters_AndPlaysClipsInstead() {
        val animator = Animator()
        val prop = GameObject("Prop").addComponent(Transform()).addComponent(animator)
        val facade = ScriptEntityImpl(prop).getComponent<ScriptAnimator>().orFail()

        assertFalse(facade.hasController)
        assertEquals("", facade.state)
        assertFalse(facade.setFloat("speed", 1f))
        assertFalse(facade.setBool("crouch", true))
        assertFalse(facade.setTrigger("jump"))
        assertEquals(0f, facade.getFloat("speed"))
        assertFalse(facade.getBool("crouch"))
        facade.play("Run")
        assertNull(animator.requestedState, "no controller: no state request")

        animator.stateMachine = controlled().stateMachine
        assertTrue(facade.hasController, "the facade reads the controller built after it was obtained")
        assertTrue(facade.setFloat("speed", 2f))
        assertEquals(2f, facade.getFloat("speed"))
        assertFalse(facade.setFloat("speed", Float.NaN))
        assertFalse(facade.setFloat("speed", Float.POSITIVE_INFINITY))
        assertEquals(2f, facade.getFloat("speed"), "refused values change nothing")
    }

    @Test
    fun AnimatorFacade_Play_RequestsTheState_ClearingThePreviousRequest() {
        val animator = controlled()
        val facade = ScriptEntityImpl(GameObject("Hero").addComponent(animator)).component("Animator") as ScriptAnimator

        facade.play("Run")
        facade.play("Jump")

        assertFalse(facade.getBool("Run"))
        assertTrue(facade.getBool("Jump"))
        assertEquals("Idle", facade.state, "transitions decide when the state changes")
        assertNull(ScriptEntityImpl(GameObject("Crate")).component("Animator"))
    }

    @Test
    fun EngineEvents_AreIgnoredOutsidePlay() {
        val game = Game("Assets/Scripts/Director.lua", LUA, LuaScriptHost(), controlled())
        game.frame()
        game.scene.isRunning = false
        game.events.publish(AnimationEvent(game.hero, "footstep", "Run"))
        game.scripting.uiClicked(game.button)
        game.scripting.uiFocusChanged(game.button, null)
        game.scene.isRunning = true
        game.frame()

        assertEquals(listOf("animator true Idle true true true true true"), game.said())
    }
}

private val KOTLIN = """
    var done = false
    onCreate { ctx ->
        ctx.events.on(ScriptAnimationEvents.EVENT) { e ->
            val m = e as ScriptAnimationEvent
            ctx.log.info("anim ${'$'}{m.entity.name} ${'$'}{m.name} ${'$'}{m.state}")
        }
        ctx.events.on(ScriptUiEvents.CLICKED) { e -> ctx.log.info("click ${'$'}{(e as ScriptUiClick).entity.name}") }
        ctx.events.on(ScriptUiEvents.FOCUS_CHANGED) { e ->
            val f = e as ScriptUiFocusChange
            ctx.log.info("focus ${'$'}{f.from?.name ?: "none"} ${'$'}{f.to?.name ?: "none"}")
        }
    }
    onUpdate { ctx, _ ->
        if (done) return@onUpdate
        done = true
        val a = ctx.scene.find("Hero")!!.getComponent<ScriptAnimator>()!!
        val mine = ctx.entity.getComponent<ScriptAnimator>() == null
        ctx.log.info("animator ${'$'}{a.hasController} ${'$'}{a.state} ${'$'}{a.setFloat("speed", 0.3f)} ${'$'}{a.setBool("crouch", true)} ${'$'}{a.setTrigger("jump")} ${'$'}{a.getBool("crouch")} ${'$'}mine")
    }
""".trimIndent()

private val LUA = """
    local done = false
    function onCreate(ctx)
      ctx.events.on("animation.event", function(e) ctx.log.info("anim " .. e.entity.name .. " " .. e.name .. " " .. e.state) end)
      ctx.events.on("ui.clicked", function(e) ctx.log.info("click " .. e.entity.name) end)
      ctx.events.on("ui.focus_changed", function(e)
        local from = e.from and e.from.name or "none"
        local to = e.to and e.to.name or "none"
        ctx.log.info("focus " .. from .. " " .. to)
      end)
    end
    function onUpdate(ctx, dt)
      if done then return end
      done = true
      local a = ctx.scene.find("Hero").getComponent("Animator")
      local mine = ctx.entity.getComponent("Animator") == nil
      ctx.log.info("animator " .. tostring(a.hasController) .. " " .. a.state .. " " .. tostring(a.setFloat("speed", 0.3)) .. " " ..
        tostring(a.setBool("crouch", true)) .. " " .. tostring(a.setTrigger("jump")) .. " " .. tostring(a.getBool("crouch")) .. " " .. tostring(mine))
    end
""".trimIndent()

private val TYPESCRIPT = """
    let done = false;
    export function onCreate(ctx: any) {
      ctx.events.on("animation.event", (e: any) => ctx.log.info("anim " + e.entity.name + " " + e.name + " " + e.state));
      ctx.events.on("ui.clicked", (e: any) => ctx.log.info("click " + e.entity.name));
      ctx.events.on("ui.focus_changed", (e: any) => ctx.log.info("focus " + (e.from ? e.from.name : "none") + " " + (e.to ? e.to.name : "none")));
    }
    export function onUpdate(ctx: any, dt: number) {
      if (done) return;
      done = true;
      const a = ctx.scene.find("Hero").getComponent("Animator");
      const mine = ctx.entity.getComponent("Animator") == null;
      ctx.log.info(["animator", a.hasController, a.state, a.setFloat("speed", 0.3), a.setBool("crouch", true), a.setTrigger("jump"), a.getBool("crouch"), mine].join(" "));
    }
""".trimIndent()
