package com.pafoid.skate.engine.gameplay.skate.input
import com.pafoid.skate.engine.gameplay.CharacterInput
import com.pafoid.skate.engine.gameplay.skate.player.ManualType
import com.pafoid.skate.engine.gameplay.skate.player.SkateCharacter
import com.pafoid.skate.engine.gameplay.skate.player.SkateControllerConfig
import com.pafoid.skate.engine.gameplay.skate.player.TrickType
import com.pafoid.skate.engine.gameplay.skate.player.standalone
import com.pafoid.skate.engine.gameplay.skate.player.update
import com.pafoid.skate.engine.gameplay.skate.skateboard.PreferredStance
import com.pafoid.skate.testing.orFail
import org.joml.Vector2f
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.cos
import kotlin.math.sin

/** Every control scheme performs the core trick set, input the way its scheme says, and lands it. */
class SkateTricksTest {

    private val dt = 1f / 60f
    private val config = SkateControllerConfig()

    private class Frame(val actions: FakeActions, val move: Vector2f = Vector2f())

    @AfterEach
    fun resetScheme() = SkateControls.select(ControlSchemes.DEFAULT.id)

    private fun hold(n: Int, frame: () -> Frame) = List(n) { frame() }

    /** 0 = right, 90 = up. */
    private fun arc(fromDeg: Float, toDeg: Float, n: Int) = List(n) { i ->
        val a = Math.toRadians((fromDeg + (toDeg - fromDeg) * i / (n - 1f)).toDouble())
        Vector2f(cos(a).toFloat(), sin(a).toFloat())
    }

    private fun stick(p: Vector2f) = Frame(FakeActions.sticks(p.x, p.y))

    private fun flickIt(trick: TrickType): List<Frame> {
        val back = hold(6) { stick(Vector2f(0f, -1f)) }
        return when (trick) {
            TrickType.OLLIE -> back + stick(Vector2f()) + hold(3) { stick(Vector2f(0f, 1f)) }
            TrickType.KICKFLIP -> back + hold(3) { stick(Vector2f(0.75f, 0.75f)) }
            TrickType.HEELFLIP -> back + hold(3) { stick(Vector2f(-0.75f, 0.75f)) }
            TrickType.SHOVE_IT -> back + arc(-90f, 0f, 6).map(::stick)
            TrickType.THREE_SIXTY_SHOVE_IT -> arc(-180f, 0f, 12).map(::stick)
            TrickType.FRONTSIDE_SHOVE_IT -> back + arc(-90f, -180f, 6).map(::stick)
            TrickType.FRONTSIDE_THREE_SIXTY_SHOVE_IT -> arc(0f, -180f, 12).map(::stick)
        }
    }

    private fun feet(trick: TrickType): List<Frame> {
        val pop = hold(3) { Frame(FakeActions.sticks(0f, -1f)) }
        fun front(x: Float, y: Float) = hold(3) { Frame(FakeActions.sticks(0f, -1f, x, y)) }
        return when (trick) {
            TrickType.OLLIE -> pop + front(0f, 1f)
            TrickType.KICKFLIP -> pop + front(-0.75f, 0.75f)
            TrickType.HEELFLIP -> pop + front(0.75f, 0.75f)
            TrickType.SHOVE_IT -> arc(-90f, -270f, 10).map(::stick) + hold(12) { stick(Vector2f(0f, 1f)) }
            TrickType.THREE_SIXTY_SHOVE_IT -> arc(-90f, -450f, 19).map(::stick) + hold(12) { stick(Vector2f(0f, -1f)) }
            else -> error("Feet has no $trick")
        }
    }

    private val ollieTap = listOf(Frame(FakeActions(pressed = setOf(SkateActions.OLLIE))), Frame(FakeActions()))

    private fun airFlip(x: Float, y: Float) =
        Frame(FakeActions(pressed = setOf(SkateActions.FLIP), values = mapOf(SkateActions.STEER to x, SkateActions.LEAN to y)))

    /** The ollie button pops on release; the flip button and a direction then flip in the air. */
    private fun buttons(trick: TrickType): List<Frame> = when (trick) {
        TrickType.OLLIE -> ollieTap
        TrickType.KICKFLIP -> ollieTap + airFlip(-1f, 0f)
        TrickType.HEELFLIP -> ollieTap + airFlip(1f, 0f)
        TrickType.SHOVE_IT -> ollieTap + airFlip(0f, -1f)
        TrickType.THREE_SIXTY_SHOVE_IT -> ollieTap + airFlip(0f, 1f)
        else -> error("Buttons has no $trick")
    }

    private fun gesture(scheme: ControlScheme, trick: TrickType) = when (scheme.style) {
        TrickStyle.FLICK_IT -> flickIt(trick)
        TrickStyle.FEET -> feet(trick)
        TrickStyle.BUTTONS -> buttons(trick)
    }

    private fun SkateCharacter.frame(f: Frame, grounded: Boolean = true): String =
        update(CharacterInput(move = f.move, grounded = grounded, horizontalSpeed = 3f, actions = f.actions), dt).state

    private val neutral get() = Frame(FakeActions())

    /** Once the rider pops, the rest of the frames happen in the air. Returns the states. */
    private fun SkateCharacter.play(frames: List<Frame>): List<String> {
        var airborne = false
        return frames.map { f -> frame(f, grounded = !airborne).also { if (it == "AIR") airborne = true } }
    }

    private fun rider(scheme: ControlScheme): SkateCharacter {
        SkateControls.select(scheme.id)
        return SkateCharacter.standalone(config).also { it.mounted = true }
    }

    /** Returns the landed trick. */
    private fun perform(scheme: ControlScheme, trick: TrickType): TrickType? {
        val rider = rider(scheme)
        repeat(5) { rider.frame(neutral) }
        val states = rider.play(gesture(scheme, trick))
        assertEquals("AIR", states.last(), "${scheme.id} $trick: the gesture must pop (states $states)")
        repeat(36) { rider.frame(neutral, grounded = false) }
        repeat(10) { rider.frame(neutral) }
        assertEquals(1, rider.landedTricks, "${scheme.id} $trick lands once")
        return rider.lastLandedTrick
    }

    @Test
    fun everyScheme_LandsTheCoreTrickSet() {
        for (scheme in ControlSchemes.all) {
            val frontside = setOf(TrickType.FRONTSIDE_SHOVE_IT, TrickType.FRONTSIDE_THREE_SIXTY_SHOVE_IT)
            for (trick in TrickType.entries - frontside.filter { scheme != ControlSchemes.FLICK_IT }.toSet()) {
                assertEquals(trick, perform(scheme, trick), "${scheme.id} $trick")
            }
        }
    }

    private fun read(scheme: ControlScheme, frames: List<Frame>): List<TrickType?> {
        val input = SkateTrickInput()
        return frames.map { input.update(it.actions, it.move, scheme, dt).trick }
    }

    @Test
    fun flickIt_NeedsThePullBack() {
        val pushedUp = listOf(stick(Vector2f())) + hold(5) { stick(Vector2f(0f, 1f)) }
        assertEquals(List(6) { null }, read(ControlSchemes.FLICK_IT, pushedUp))
    }

    @Test
    fun aTrickFiresOnce_UntilTheSticksComeBackToTheCentre() {
        val twice = flickIt(TrickType.OLLIE) + hold(5) { stick(Vector2f(0f, 1f)) } + flickIt(TrickType.OLLIE)
        assertEquals(1, read(ControlSchemes.FLICK_IT, twice).count { it != null })

        val again = flickIt(TrickType.OLLIE) + stick(Vector2f()) + flickIt(TrickType.KICKFLIP)
        assertEquals(listOf(TrickType.OLLIE, TrickType.KICKFLIP), read(ControlSchemes.FLICK_IT, again).filterNotNull())
    }

    @Test
    fun feet_FrontFootWithoutAPop_IsNoTrick() {
        val lean = hold(6) { Frame(FakeActions.sticks(fx = -0.75f, fy = 0.75f)) }
        assertEquals(List(6) { null }, read(ControlSchemes.FEET, lean))
    }

    private fun manuals(frames: List<Frame>): List<ManualType?> {
        val input = SkateTrickInput()
        return frames.map { input.update(it.actions, Vector2f(), ControlSchemes.FLICK_IT, dt).manual }
    }

    @Test
    fun flickIt_HalfPulledStick_ManualsAfterAMoment_ForwardIsANoseManual() {
        val back = manuals(hold(12) { stick(Vector2f(0f, -0.4f)) })
        assertNull(back.first(), "not at once: a pull to the preload passes the band")
        assertEquals(ManualType.MANUAL, back.last())
        assertEquals(ManualType.NOSE_MANUAL, manuals(hold(12) { stick(Vector2f(0f, 0.4f)) }).last())
    }

    @Test
    fun flickIt_FastPullToThePreload_IsNoManual_ButAManualStaysWhilePulledFurther() {
        val fast = listOf(stick(Vector2f(0f, -0.4f))) + hold(10) { stick(Vector2f(0f, -1f)) }
        assertEquals(List(11) { null }, manuals(fast))
        val held = hold(12) { stick(Vector2f(0f, -0.4f)) } + hold(3) { stick(Vector2f(0f, -1f)) } + stick(Vector2f())
        assertEquals(listOf(ManualType.MANUAL, ManualType.MANUAL, ManualType.MANUAL, null), manuals(held).takeLast(4))
    }

    @Test
    fun flickIt_HalfPulledStick_RollsIntoAManual() {
        val rider = rider(ControlSchemes.FLICK_IT)
        repeat(5) { rider.frame(neutral) }
        val states = hold(15) { stick(Vector2f(0f, -0.4f)) }.map { rider.frame(it) }
        assertEquals("MANUAL", states.last())
        assertEquals("RIDE", rider.frame(neutral), "letting the stick go ends it")
    }

    @Test
    fun ollieButton_PopsOnRelease_HigherWhenHeld() {
        val input = SkateTrickInput()
        val scheme = ControlSchemes.BUTTONS
        val press = input.update(FakeActions(pressed = setOf(SkateActions.OLLIE)), Vector2f(), scheme, dt)
        assertEquals(false, press.ollie, "pressing only crouches")
        val tap = input.update(FakeActions(), Vector2f(), scheme, dt)
        assertTrue(tap.ollie)
        assertEquals(scheme.tricks.ollieMinPop, tap.popStrength, 0.1f)

        input.update(FakeActions(pressed = setOf(SkateActions.OLLIE)), Vector2f(), scheme, dt)
        repeat(30) { input.update(FakeActions(down = setOf(SkateActions.OLLIE)), Vector2f(), scheme, dt) }
        assertEquals(1f, input.update(FakeActions(), Vector2f(), scheme, dt).popStrength)
    }

    @Test
    fun flipButton_OnTheGround_DoesNotPop() {
        val rider = rider(ControlSchemes.BUTTONS)
        repeat(5) { rider.frame(neutral) }
        assertNotEquals("AIR", rider.frame(airFlip(-1f, 0f)))
        assertNotEquals("AIR", rider.frame(neutral))
    }

    @Test
    fun rideMove_SteersAndLeans() {
        val feet = FakeActions(values = mapOf(SkateActions.STEER to -0.8f, SkateActions.FRONT_Y to 0.3f))
        assertEquals(Vector2f(-0.8f, 0.3f), SkateIntent.rideMove(feet))
        val flickIt = FakeActions(values = mapOf(SkateActions.STEER to 0.5f, SkateActions.LEAN to -0.2f))
        assertEquals(Vector2f(0.5f, -0.2f), SkateIntent.rideMove(flickIt))
    }

    @Test
    fun flickIt_AManualIsBalancedOnTheTrickStick_InsideTheHalfBand() {
        val input = SkateTrickInput()
        val s = ControlSchemes.FLICK_IT.tricks
        fun lean(y: Float, balancing: Boolean = true): Float {
            input.update(FakeActions.sticks(0f, y), Vector2f(), ControlSchemes.FLICK_IT, dt)
            return input.stickLean(ControlSchemes.FLICK_IT, balancing)
        }
        val middle = (s.manualMin + s.preload) / 2f
        assertEquals(0f, lean(-middle), 1e-4f)
        assertEquals(1f, lean(-s.manualMin), 1e-4f, "toward the centre leans forward")
        assertEquals(-1f, lean(-s.preload + 1e-4f), 1e-2f)
        assertEquals(-1f, lean(s.manualMin), 1e-4f, "a nose manual: toward the centre leans back")
        assertEquals(0f, lean(-1f), "pulled back to pop")
        assertEquals(-1f, lean(-middle, balancing = false), "half back picks a 5-0")
        assertEquals(0f, lean(0f, balancing = false))
    }

    @Test
    fun flickIt_XPushesWithTheLeftFoot_MongoForARegularRider() {
        val left = SkateIntent.read(
            CharacterInput(actions = FakeActions(down = setOf(SkateActions.PUSH_LEFT))),
            config.input, ControlSchemes.FLICK_IT, Vector2f(),
        )
        assertTrue(left.pushHeld)
        assertEquals(PushFoot.LEFT, left.pushFoot)
        assertEquals(listOf(true, false), PreferredStance.entries.map { PushFoot.LEFT.isMongo(it) })
        assertEquals(listOf(false, true), PreferredStance.entries.map { PushFoot.RIGHT.isMongo(it) })
    }

    @Test
    fun leftStick_PushesAndBrakes_OnlyInButtonsOnThePad() {
        fun intent(scheme: ControlScheme, y: Float, keyboard: Boolean = false) =
            SkateIntent.read(CharacterInput(digitalMove = keyboard, actions = FakeActions()), config.input, scheme, Vector2f(0f, y))
        assertTrue(intent(ControlSchemes.BUTTONS, 1f).pushHeld)
        assertTrue(intent(ControlSchemes.BUTTONS, -1f).brakeHeld)
        assertEquals(false, intent(ControlSchemes.FLICK_IT, 1f).pushHeld, "Flick-it pushes with A")
        assertEquals(false, intent(ControlSchemes.FLICK_IT, -1f).brakeHeld, "Flick-it brakes with B")
        assertEquals(false, intent(ControlSchemes.BUTTONS, 1f, keyboard = true).pushHeld, "the keyboard pushes with its own key")
    }

    @Test
    fun landingBeforeTheFlipIsDone_IsABail() {
        val rider = rider(ControlSchemes.BUTTONS)
        rider.frame(neutral)
        rider.play(buttons(TrickType.KICKFLIP))
        repeat(11) { rider.frame(neutral, grounded = false) }

        assertEquals("BAIL", rider.frame(neutral))
        assertEquals(0, rider.landedTricks)
    }

    @Test
    fun buttons_FlipAfterTheOllie_TurnsItIntoAFlipTrick() {
        val rider = rider(ControlSchemes.BUTTONS)
        rider.frame(neutral)
        rider.play(ollieTap)
        assertEquals(TrickType.OLLIE, rider.trick)
        rider.frame(neutral, grounded = false)

        rider.frame(airFlip(1f, 0f), grounded = false)

        assertEquals(TrickType.HEELFLIP, rider.trick)
    }

    @Test
    fun boardSpinsThroughTheTrick() {
        val rider = rider(ControlSchemes.BUTTONS)
        rider.frame(neutral)
        assertNull(rider.mountSpin)
        rider.play(buttons(TrickType.SHOVE_IT))
        repeat(9) { rider.frame(neutral, grounded = false) }

        val turned = 180f * com.pafoid.skate.engine.gameplay.Flick.timing(config.tricks.trickFlick.snap, rider.skate.trickTime / config.tricks.shoveItSec)
        val nose = rider.mountSpin.orFail().transform(org.joml.Vector3f(0f, 0f, 1f))
        assertEquals(kotlin.math.sin(Math.toRadians(turned.toDouble())).toFloat(), kotlin.math.abs(nose.x), 0.01f)
        assertTrue(turned > 90f, "the flick is fast at first")
    }
}
