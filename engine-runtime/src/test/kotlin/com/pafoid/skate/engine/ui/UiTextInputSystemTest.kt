package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.input.InputReader
import com.pafoid.skate.engine.requireComponent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Keyboard typing, the gamepad's on-screen keyboard, pointer use and submit events of a text input. */
class UiTextInputSystemTest {

    private val screen = UiScreenSize(1000, 1000)
    private val layout = UiLayoutSystem(screen = { screen })
    private val events = EventSystem()
    private val input = UiInputSystem { UiInputFrame() }.also { it.events = events }
    private val submits = mutableListOf<Pair<GameObject, String>>()
    private var cancels = 0

    init {
        events.subscribe(UiTextSubmitted::class) { submits += it.input to it.text }
    }

    private val canvas = GameObject("Canvas").apply {
        addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL).also { it.onCancel = { cancels++ } })
    }
    private val nameInput = GameObject("NameInput").apply {
        addComponent(UIElementComponent().placed(0f, 0f, 100f, 100f, 400f, 64f))
        addComponent(UITextInputComponent(maxLength = 6))
    }.also { canvas.addChild(it) }
    private val okButton = GameObject("Ok").apply {
        addComponent(UIElementComponent().placed(0f, 0f, 100f, 300f, 200f, 80f))
        addComponent(UIButtonComponent())
    }.also { canvas.addChild(it) }

    private val field get() = nameInput.requireComponent<UITextInputComponent>()

    private fun frame(f: UiInputFrame = UiInputFrame()) {
        layout.layoutCanvas(canvas, screen)
        input.process(listOf(canvas), f)
    }

    private fun focusField() {
        frame(UiInputFrame(next = true))
        assertEquals(nameInput.uId, input.focusedId)
    }

    private fun click(x: Float, y: Float) {
        frame(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        frame(UiInputFrame(x, y, pointerReleased = true))
    }

    private fun panel() = UiOnScreenKeyboard.panelRect(canvas.requireComponent<UICanvasComponent>().rootRect)

    @Test
    fun TypedTextAndBackspace_GoToTheFocusedField_EnterSubmits() {
        val submitted = mutableListOf<String>()
        field.onSubmitted = { submitted += it }
        focusField()
        frame(UiInputFrame().withText(typed = "Bo"))
        frame(UiInputFrame().withText(erase = true))
        frame(UiInputFrame().withText(typed = "ob"))
        assertEquals("Bob", field.text)
        assertTrue(input.consumedInput, "gameplay can ignore keys while a text input has the focus")
        frame(UiInputFrame(confirm = true))
        assertEquals(listOf(nameInput to "Bob"), submits)
        assertEquals(listOf("Bob"), submitted)
        assertFalse(field.keyboardOpen, "Enter on a keyboard does not open the on-screen keyboard")
    }

    @Test
    fun Typing_LastsWhileAFieldHasTheFocus_AndAClickOnNothingEndsIt() {
        frame()
        assertFalse(input.typing)
        focusField()
        assertTrue(input.typing)
        click(900f, 900f)
        assertFalse(input.typing)
        assertEquals(null, input.focusedId)

        click(200f, 120f)
        assertTrue(input.typing)
        click(200f, 340f)
        assertFalse(input.typing, "another widget has the focus")

        focusField()
        input.reset(listOf(canvas))
        assertFalse(input.typing)
    }

    @Test
    fun Typing_InAModalDialog_SurvivesAClickOnNothing() {
        canvas.getComponent<UICanvasComponent>()?.modal = true
        frame()
        assertTrue(input.typing, "a modal dialog focuses its first widget")
        click(900f, 900f)
        assertTrue(input.typing)
    }

    @Test
    fun TypedText_WithoutTheFocus_ChangesNothing() {
        frame(UiInputFrame().withText(typed = "x"))
        assertEquals("", field.text)
        assertFalse(field.typing)
    }

    @Test
    fun GamepadConfirm_OpensTheKeyboard_DirectionsMoveItsCursorNotTheFocus() {
        focusField()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        assertTrue(field.keyboardOpen)
        assertEquals(emptyList<Pair<GameObject, String>>(), submits)

        frame(UiInputFrame(navigate = setOf(UiDirection.DOWN)).withText(gamepad = true))
        assertEquals(nameInput.uId, input.focusedId, "the focus stays on the field")
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        assertEquals("K", field.text)
        assertTrue(field.keyboardOpen)
    }

    @Test
    fun Cancel_ClosesTheKeyboard_WithoutSubmitting_OrBackingOutOfTheDialog() {
        focusField()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        frame(UiInputFrame(cancel = true).withText(gamepad = true))
        assertFalse(field.keyboardOpen)
        assertEquals(0, cancels)
        assertEquals(emptyList<Pair<GameObject, String>>(), submits)
        frame(UiInputFrame(cancel = true).withText(gamepad = true))
        assertEquals(1, cancels, "with the keyboard closed, cancel backs out again")
    }

    @Test
    fun StartOrTheDoneKey_CloseTheKeyboardAndSubmit() {
        focusField()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        frame(UiInputFrame(pause = true).withText(gamepad = true))
        assertFalse(field.keyboardOpen)
        assertEquals(listOf(nameInput to "A"), submits)

        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        frame(UiInputFrame(navigate = setOf(UiDirection.UP)).withText(gamepad = true))
        frame(UiInputFrame(navigate = setOf(UiDirection.LEFT)).withText(gamepad = true))
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        assertFalse(field.keyboardOpen)
        assertEquals(listOf(nameInput to "A", nameInput to "A"), submits)
    }

    @Test
    fun Enter_WhileTheKeyboardIsOpen_Submits() {
        focusField()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        frame(UiInputFrame().withText(typed = "Zed"))
        frame(UiInputFrame(confirm = true))
        assertFalse(field.keyboardOpen)
        assertEquals(listOf(nameInput to "Zed"), submits)
    }

    @Test
    fun SecondClick_OpensTheKeyboard_AClickOnAKeyTypesIt_AClickAwayClosesIt() {
        click(300f, 132f)
        assertFalse(field.keyboardOpen, "the first click only focuses")
        assertTrue(field.typing, "the caret shows after a click")
        val outline = nameInput.requireComponent<UIElementComponent>().focused
        assertFalse(outline, "the focus outline stays hidden after mouse use")
        click(300f, 132f)
        assertTrue(field.keyboardOpen)

        val c = UiOnScreenKeyboard.keyRects(panel()).first { it.first.char == 'C' }.second
        click(c.x + c.w / 2f, c.y + c.h / 2f)
        assertEquals("C", field.text)
        assertTrue(field.keyboardOpen)

        click(900f, 50f)
        assertFalse(field.keyboardOpen)
        assertEquals(emptyList<Pair<GameObject, String>>(), submits)
    }

    @Test
    fun HoveringAnotherWidget_KeepsTheFocusOnTheOpenKeyboard() {
        focusField()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        frame(UiInputFrame(150f, 320f))
        frame(UiInputFrame(160f, 330f))
        assertEquals(nameInput.uId, input.focusedId)
        assertTrue(field.keyboardOpen)
    }

    @Test
    fun TheKeyboardCloses_WhenTheFocusMovesAway_OrTheFieldHides() {
        focusField()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        okButton.requireComponent<UIElementComponent>().requestFocus()
        frame()
        assertFalse(field.keyboardOpen)
        assertEquals(okButton.uId, input.focusedId)

        nameInput.requireComponent<UIElementComponent>().requestFocus()
        frame()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        assertTrue(field.keyboardOpen)
        nameInput.requireComponent<UIElementComponent>().visible = false
        frame()
        assertFalse(field.keyboardOpen)
    }

    @Test
    fun Reset_ClosesTheKeyboard() {
        focusField()
        frame(UiInputFrame(confirm = true).withText(gamepad = true))
        assertTrue(field.typing)
        input.reset(listOf(canvas))
        assertFalse(field.keyboardOpen)
        assertFalse(field.typing)
    }

    @Test
    fun ReaderSource_CarriesTypedTextBackspaceAndScheme_AndIdleDropsTypedText() {
        val reader = mockk<InputReader>(relaxed = true)
        every { reader.wasKeyPressed(UI_KEY_BACKSPACE) } returns true
        val pending = StringBuilder()
        fun take() = pending.toString().also { pending.setLength(0) }
        val source = ReaderUiInputSource(reader, typed = ::take, gamepad = { true })

        pending.append("hé")
        val f = source.frame(1f / 60f)
        assertEquals("hé", f.typed)
        assertTrue(f.erase)
        assertTrue(f.gamepad)

        pending.append("typed while stopped")
        source.idle()
        assertEquals("", source.frame(1f / 60f).typed)
    }
}
