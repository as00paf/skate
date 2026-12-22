package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.Component
import com.pafoid.skate.engine.getComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PauseMenuPageTest {

    private val applied = mutableListOf<String>()
    private val near = option("cam.near").also { it.group = "cam" }
    private val far = option("cam.far").also { it.group = "cam" }
    private val extras = (1..5).map { option("demo.$it") }

    private val pause = PauseMenuSystem(
        setFrozen = {},
        options = GameOptions().apply { (extras + near + far).forEach(::register) },
    ).also { it.init(playingLevel()) }
    private var frame = UiInputFrame()
    private val input = UiInputSystem { frame }

    private fun option(id: String) =
        GameOption(id, listOf("a", "b", "c"), "a", { "$id.$it" }, { applied += "$id=$it" })

    private val root get() = requireNotNull(pause.menu) { "no menu" }
    private val canvas get() = root.require<UICanvasComponent>()

    private fun row(name: String) = requireNotNull(PauseMenu.find(root, name)) { "no row $name" }
    private fun optionRow(option: GameOption) = row(PauseMenu.OPTION_PREFIX + option.id)
    private fun rect(go: GameObject) = go.require<UIElementComponent>().rect
    private fun focused() = root.let(UiTree::elements).firstOrNull { it.element.focused }?.go?.name

    private fun step(next: UiInputFrame = UiInputFrame(), size: UiScreenSize = UiScreenSize(1920, 1080)) {
        frame = next
        pause.update(1f / 60f)
        UiLayoutSystem(screen = { size }).layoutCanvas(root, size)
        input.process(listOf(root), next)
    }

    private fun press(direction: UiDirection) = step(UiInputFrame(navigate = setOf(direction)))
    private fun confirm() = step(UiInputFrame(confirm = true))

    private fun openPage() {
        pause.open()
        pause.openPage("cam")
        step()
    }

    private fun clickAt(x: Float, y: Float) {
        step(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        step(UiInputFrame(x, y, pointerReleased = true))
    }

    @Test
    fun leftAndRight_StepTheFocusedOption_AndTheFocusStays() {
        openPage()

        press(UiDirection.LEFT)
        assertEquals("c", pause.valueOf(near))
        press(UiDirection.RIGHT)
        press(UiDirection.RIGHT)
        assertEquals("b", pause.valueOf(near))
        assertEquals("cam.near=b", applied.last())
        assertEquals("cam.near.b", optionRow(near).require<UIButtonComponent>().labelKey)
        step()
        assertEquals(PauseMenu.OPTION_PREFIX + near.id, focused())
    }

    @Test
    fun resetRow_PutsTheGroupBackToItsDefaults_AndLeavesTheOthers() {
        pause.cycle(extras.first())
        openPage()
        press(UiDirection.RIGHT)
        press(UiDirection.DOWN)
        press(UiDirection.LEFT)
        assertEquals(listOf("b", "c"), listOf(near, far).map(pause::valueOf))

        press(UiDirection.DOWN)
        confirm()

        assertEquals(listOf("a", "a"), listOf(near, far).map(pause::valueOf))
        assertEquals("b", pause.valueOf(extras.first()))
        assertEquals("cam.far.a", optionRow(far).require<UIButtonComponent>().labelKey)
    }

    @Test
    fun clickOnTheLeftArrow_StepsBack_AndElsewhereSteps_Forward() {
        openPage()
        val r = rect(optionRow(near))
        val s = canvas.scale

        clickAt((r.x + 10f) * s, r.centerY * s)
        assertEquals("c", pause.valueOf(near))
        clickAt((r.right - 10f) * s, r.centerY * s)
        clickAt(r.centerX * s, r.centerY * s)
        assertEquals("b", pause.valueOf(near))
    }

    @Test
    fun page_DocksLeftUnderItsOwnTitle_AndTheMainPageComesBackAsAuthored() {
        pause.open()
        step()
        val panel = row(PauseMenu.PANEL)
        val main = rect(panel)
        val title = row(PauseMenu.TITLE).require<UITextComponent>()
        val dim = row(PauseMenu.DIM).require<UIImageComponent>().tint
        val mainDim = dim.w

        pause.openPage("cam")
        step()
        assertEquals("pause.group.cam", title.key)
        assertTrue(rect(panel).right < canvas.width / 2f, "the middle of the screen stays free: ${rect(panel)}")
        assertTrue(dim.w < mainDim)

        pause.openPage(null)
        step()
        assertEquals("pause.title", title.key)
        assertEquals(main, rect(panel))
        assertEquals(mainDim, dim.w)
    }

    @Test
    fun menuTallerThanTheScreen_IsScaledToFit_OnEveryScreen() {
        pause.open()
        listOf(1920 to 1080, 2560 to 1080, 1280 to 960, 1080 to 2400).forEach { (w, h) ->
            step(size = UiScreenSize(w, h))
            val r = rect(row(PauseMenu.PANEL))
            val fits = r.x >= 0f && r.y >= 0f && r.right <= canvas.width && r.bottom <= canvas.height
            assertTrue(fits, "$r outside ${canvas.width} x ${canvas.height} at $w x $h")
        }
    }
}

private inline fun <reified T : Component> GameObject.require(): T =
    requireNotNull(getComponent<T>()) { "$name has no ${T::class.simpleName}" }
