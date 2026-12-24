package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.core.StringSource
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.render.ui.UiDrawList
import com.pafoid.skate.engine.render.ui.UiFont
import com.pafoid.skate.engine.requireComponent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A button label takes args like a text, can be changed at runtime ([UIButtonComponent.setLabel], what a script
 * calls), and an arg written `@key` is that key's text in the current locale.
 */
class UiButtonLabelArgsTest {
    private fun table(vararg lines: String) = lines.joinToString("\n", postfix = "\n")

    private val strings = StringManager(LoggerService().apply { consoleSink = { _, _ -> } }, logSource = "game").apply {
        addStrings(
            StringSource.memory(
                "game",
                mapOf(
                    "hud.properties" to table(
                        "hud.picked=Picked up %s", "hud.equip=Equip %s (%s)", "items.sword=Sword", "hud.plain=Plain",
                        "hud.kills.one=%d %s kill", "hud.kills.other=%d %s kills",
                    ),
                    "hud_fr.properties" to table(
                        "hud.picked=Ramassé : %s", "hud.equip=Équiper %s (%s)", "items.sword=Épée", "hud.plain=Simple",
                    ),
                ).mapValues { it.value.toByteArray(Charsets.UTF_8) },
            ),
        )
        setLocale("en")
    }

    private val drawn = mutableListOf<String>()
    private val font = object : UiFont {
        override fun measure(text: String, size: Float) = text.length * size * 0.5f
        override fun draw(
            list: UiDrawList, text: String, x: Float, y: Float, size: Float, r: Float, g: Float, b: Float, a: Float,
        ): Float {
            drawn += text
            return 0f
        }
    }
    private val system = UiRenderSystem({ null }, strings, { font }, { null })
    private val canvas = GameObject("Canvas").apply {
        addComponent(UICanvasComponent(scaleMode = UiScaleMode.CONSTANT_PIXEL))
    }
    private val button = GameObject("EquipButton").apply {
        addComponent(UIElementComponent().placed(0f, 0f, 100f, 100f, 400f, 64f))
        addComponent(UIButtonComponent(labelKey = "hud.plain"))
    }.also { canvas.addChild(it) }.requireComponent<UIButtonComponent>()

    private fun draw(): List<String> {
        drawn.clear()
        UiLayoutSystem(screen = { UiScreenSize(1280, 720) }).layoutCanvas(canvas, UiScreenSize(1280, 720))
        system.draw(UiDrawList(), listOf(canvas))
        return drawn.toList()
    }

    @Test
    fun SetLabel_ChangesTheDrawnLabel_WithItsArgs() {
        assertEquals(listOf("Plain"), draw())

        button.setLabel("hud.equip", listOf("@items.sword", "2"))

        assertEquals(listOf("Equip Sword (2)"), draw())
        assertEquals("hud.equip", button.labelKey)
        assertEquals(listOf("@items.sword", "2"), button.labelArgs)
    }

    @Test
    fun KeyArgs_FollowTheLocale_InEnglishAndFrench() {
        button.setLabel("hud.picked", listOf("@items.sword"))
        val text = GameObject("PickedText").apply {
            addComponent(UIElementComponent().placed(0f, 0f, 100f, 300f, 400f, 64f))
            addComponent(UITextComponent(key = "hud.picked", args = listOf("@items.sword")))
        }
        canvas.addChild(text)

        assertEquals(listOf("Picked up Sword", "Picked up Sword"), draw())
        strings.setLocale("fr")
        assertEquals(listOf("Ramassé : Épée", "Ramassé : Épée"), draw())
    }

    @Test
    fun Arg_PlainValuesStayAsTheyAre_DoubleAtEscapesALiteralAt() {
        assertEquals("42", UiTextArgs.arg(strings, "42"))
        assertEquals("items.sword", UiTextArgs.arg(strings, "items.sword"), "only an @ arg is a key")
        assertEquals("Sword", UiTextArgs.arg(strings, "@items.sword"))
        assertEquals("@bob", UiTextArgs.arg(strings, "@@bob"))
        assertEquals("@", UiTextArgs.arg(strings, "@"))
        assertEquals("Picked up @bob", UiTextArgs.text(strings, "hud.picked", listOf("@@bob")))
    }

    @Test
    fun QuantityText_TakesKeyArgsAfterTheCount() {
        assertEquals("1 Sword kill", UiTextArgs.text(strings, "hud.kills", listOf("@items.sword"), quantity = 1))
        assertEquals("3 Sword kills", UiTextArgs.text(strings, "hud.kills", listOf("@items.sword"), quantity = 3))
    }

    @Test
    fun ButtonWithoutArgs_KeepsItsKeyText_AndSetLabelCopiesTheArgs() {
        val args = mutableListOf("@items.sword", "1")
        button.setLabel("hud.equip", args)
        args[1] = "9"
        assertEquals(listOf("Equip Sword (1)"), draw(), "a later change to the caller's list does not leak in")
        button.setLabel("hud.plain")
        assertEquals(listOf("Plain"), draw())
    }
}
