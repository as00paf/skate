package com.pafoid.skate.engine.ui.skills

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.serialization.Serializer
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.gameplay.skills.DEFAULT_SKILL_PROFILE
import com.pafoid.skate.engine.gameplay.skills.SkillDefinition
import com.pafoid.skate.engine.gameplay.skills.SkillRequirement
import com.pafoid.skate.engine.gameplay.skills.SkillService
import com.pafoid.skate.engine.gameplay.skills.SkillSet
import com.pafoid.skate.engine.gameplay.skills.SkillTree
import com.pafoid.skate.engine.gameplay.skills.SkillsComponent
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UiInputFrame
import com.pafoid.skate.engine.ui.UiInputSystem
import com.pafoid.skate.engine.ui.UiKind
import com.pafoid.skate.engine.ui.UiLayoutSystem
import com.pafoid.skate.engine.ui.UiRectF
import com.pafoid.skate.engine.ui.UiScreenSize
import com.pafoid.skate.engine.ui.UiTree
import com.pafoid.skate.engine.ui.playingLevel
import com.pafoid.skate.testing.orFail
import org.joml.Vector4f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

private const val P1 = DEFAULT_SKILL_PROFILE

class SkillTreeSystemTest {
    private val skills = SkillService().apply { define(SKILL_UI_SET) }
    private val scene = playingLevel(UiKind.SKILL_TREE)
    private val system = SkillTreeSystem(skills).also { it.init(scene) }
    private val input = UiInputSystem { UiInputFrame() }
    private var size = UiScreenSize(1920, 1080)
    private val layout = UiLayoutSystem(screen = { size })
    private val screen get() = system.screen.orFail()

    private fun frame(f: UiInputFrame = UiInputFrame(-1f, -1f)) {
        system.update(0f)
        layout.layoutCanvas(screen, size)
        input.process(listOf(screen), f)
    }

    private fun open() {
        system.open()
        frame()
        frame()
    }

    private fun click(name: String) {
        val scale = screen.getComponent<UICanvasComponent>().orFail().scale
        val rect = screen.part(name).element().rect
        val x = rect.centerX * scale
        val y = rect.centerY * scale
        frame(UiInputFrame(x, y))
        frame(UiInputFrame(x, y, pointerDown = true, pointerPressed = true))
        frame(UiInputFrame(x, y, pointerReleased = true))
        frame(UiInputFrame(x, y))
    }

    private fun status() = screen.part(SkillTreeWidget.STATUS).let { it.textKey() to it.textArgs() }

    private fun UiRectF.isInside(outer: UiRectF) =
        x >= outer.x - 0.1f && y >= outer.y - 0.1f && right <= outer.right + 0.1f && bottom <= outer.bottom + 0.1f

    private fun UiRectF.overlaps(other: UiRectF) =
        x < other.right && other.x < right && y < other.bottom && other.y < bottom

    @ParameterizedTest
    @CsvSource("1920,1080", "1440,1080", "1280,720", "1024,768")
    fun Layout_FitsWideAndFourByThreeScreens(width: Int, height: Int) {
        size = UiScreenSize(width, height)
        open()
        val canvas = screen.getComponent<UICanvasComponent>().orFail()
        val panel = screen.part(SkillTreeWidget.PANEL)
        assertTrue(panel.element().rect.isInside(UiRectF(0f, 0f, canvas.width, canvas.height)), "panel on screen")
        UiTree.elements(screen).filter { it.go !== screen && it.go.name != "Dim" }.forEach {
            assertTrue(it.element.rect.isInside(panel.element().rect), "${it.go.name} ${it.element.rect}")
        }
        val rows = panel.children.map { it.element().rect }
        rows.zipWithNext().forEach { (upper, lower) -> assertTrue(upper.bottom <= lower.y, "$upper over $lower") }
        val nodes = listOf("feet", "dash", "focus").map { screen.part("Skill:$it").element().rect }
        nodes.forEach { a -> nodes.filter { it !== a }.forEach { b -> assertFalse(a.overlaps(b), "$a over $b") } }
        assertEquals(panel.element().rect.centerX, nodes[0].centerX, 0.1f)

        listOf("feet", "dash").forEach { skills.grant(P1, it) }
        click("Skill:dash")
        val buttons = screen.part(SkillTreeWidget.BUTTONS).element().rect
        click(SkillTreeWidget.ASSIGN)
        assertEquals(buttons, screen.part(SkillTreeWidget.SLOTS).element().rect, "the slots replace the buttons")
        screen.part(SkillTreeWidget.SLOTS).children.forEach {
            assertTrue(it.element().rect.isInside(buttons), "${it.name} ${it.element().rect}")
        }
    }

    @Test
    fun Mouse_FirstClickSelectsAndTheSecondUnlocks() {
        open()
        click("Skill:dash")
        assertEquals("dash", system.selected)
        assertEquals("dash.text", screen.part(SkillTreeWidget.DESCRIPTION).textKey())
        click("Skill:feet")
        assertEquals(0, skills.progress(P1).rank("feet"))
        click("Skill:feet")
        assertEquals(1, skills.progress(P1).rank("feet"))
        assertEquals(listOf("1"), screen.part(SkillTreeWidget.POINTS).textArgs())
        assertEquals(listOf("1", "3"), screen.part("Skill:feet").part(SkillTreeWidget.RANK).textArgs())
        click(SkillTreeWidget.UNLOCK)
        assertEquals(2, skills.progress(P1).rank("feet"))
        click(SkillTreeWidget.RESET)
        assertEquals(0, skills.progress(P1).rank("feet"))
    }

    @Test
    fun Assign_MovesTheSkillOutOfItsDefaultSlotAndOnlyTakesActiveSkillsThePlayerHas() {
        scene.addChild(
            GameObject("Hero").addComponent(PlayerController())
                .addComponent(SkillsComponent(slots = mutableListOf("skill.slot1=dash", "attack=focus"))),
        )
        open()
        assertFalse(screen.part(SkillTreeWidget.ASSIGN).element().interactable, "a passive skill")
        skills.grant(P1, "feet")
        click("Skill:dash")
        assertFalse(screen.part(SkillTreeWidget.ASSIGN).element().interactable, "a locked skill")
        skills.grant(P1, "dash")
        frame()
        assertTrue(screen.part(SkillTreeWidget.BUTTONS).element().shown)

        click(SkillTreeWidget.ASSIGN)
        frame()
        assertEquals("dash", system.assigning)
        assertEquals("skills.status.slot" to listOf("@dash.name"), status())
        assertFalse(screen.part(SkillTreeWidget.BUTTONS).element().shown)
        val label = { slot: String -> screen.part("Slot:$slot").getComponent<UIButtonComponent>().orFail() }
        assertEquals(listOf("{action:skill.slot1}", "@dash.name"), label("skill.slot1").labelArgs)
        assertEquals("skills.slot.empty", label("skill.slot2").labelKey)
        assertEquals(listOf("{action:attack}", "@focus.name"), label("attack").labelArgs, "a slot of the game's own")

        click("Slot:skill.slot2")
        assertNull(system.assigning)
        assertEquals(mapOf("skill.slot1" to "", "skill.slot2" to "dash"), skills.progress(P1).slots)
        assertTrue(screen.part(SkillTreeWidget.BUTTONS).element().shown)
    }

    @Test
    fun Assign_EndsWhenAnotherSkillOrTreeIsSelected() {
        listOf("feet", "dash").forEach { skills.grant(P1, it) }
        open()
        for (other in listOf("Skill:feet", "Tab:mind")) {
            click("Tab:body")
            click("Skill:dash")
            click(SkillTreeWidget.ASSIGN)
            assertEquals("dash", system.assigning)
            click(other)
            assertNull(system.assigning)
        }
        assertEquals(emptyMap<String, String>(), skills.progress(P1).slots)
    }

    @Test
    fun Colours_TellTheStatesApartFrameAfterFrame() {
        open()
        val colour = { skill: String ->
            Vector4f(screen.part("Skill:$skill").getComponent<UIButtonComponent>().orFail().normalColor)
        }
        val locked = colour("dash")
        val available = colour("feet")
        assertEquals(locked, colour("focus"))
        skills.unlock(P1, "feet")
        repeat(3) { frame() }
        val unlocked = colour("feet")
        assertEquals(available, colour("dash"))
        assertEquals(locked, colour("focus"))
        repeat(2) { skills.grant(P1, "feet") }
        frame()
        assertEquals(4, setOf(locked, available, unlocked, colour("feet")).size)
    }

    @Test
    fun Status_SaysWhatTheSkillCostsOrMisses() {
        open()
        assertEquals("skills.status.cost" to listOf("1"), status())
        click("Skill:focus")
        assertEquals("skills.status.skill" to listOf("@feet.name", "2"), status())
        repeat(3) { skills.grant(P1, "feet") }
        frame()
        assertEquals("skills.status.cost", status().first)
        skills.grant(P1, "dash")
        frame()
        assertEquals("skills.status.excluded", status().first)
        click("Skill:feet")
        assertEquals("skills.status.max_rank", status().first)
        click("Tab:mind")
        assertEquals("skills.status.level" to listOf("2"), status())
        skills.addXp(P1, 100)
        repeat(3) { skills.unlock(P1, "deep") }
        frame()
        assertEquals("skills.status.max_rank", status().first)
    }

    @Test
    fun Status_KeepsAHiddenSkillSecretAndExplainsAChoice() {
        val root = SkillDefinition("root", "t", "root", "", hidden = true)
        val needs = listOf(SkillRequirement("root"), SkillRequirement("other"))
        skills.define(
            SkillSet(
                listOf(SkillTree("t", "t")),
                listOf(
                    root,
                    SkillDefinition("other", "t", "other", "", column = 1, cost = 9),
                    SkillDefinition("after", "t", "after", "", column = 2, requires = needs.take(1)),
                    SkillDefinition("either", "t", "either", "", column = 3, requires = needs, requiresAny = true),
                ),
            ),
        )
        open()
        assertNull(screen.part(SkillTreeWidget.AREA).child("Skill:root"))
        click("Skill:after")
        assertEquals("skills.status.other_skill", status().first)
        click("Skill:either")
        assertEquals("skills.status.any_skill", status().first)
        click("Skill:other")
        assertEquals("skills.status.points" to listOf("9", "0"), status())
        skills.grant(P1, "root")
        frame()
        assertEquals("Skill:root", screen.part(SkillTreeWidget.AREA).child("Skill:root")?.name)
    }

    @Test
    fun Screen_StaysOutOfScenesWithoutItAndOfTheSceneFile() {
        val bare = Scene("Racing").apply { isRunning = true }
        val none = SkillTreeSystem(skills).also { it.init(bare) }
        none.update(0f)
        none.open()
        assertFalse(none.isOpen)
        assertTrue(bare.children.isEmpty())

        val before = Serializer().encode(scene.children.first())
        open()
        assertFalse(Serializer().encode(screen).contains("Skill:feet"))
        assertFalse(before.contains("Skill:feet"))
    }

    @Test
    fun Stop_ClosesTheScreen() {
        var frozen = false
        val stopping = SkillTreeSystem(skills, setFrozen = { frozen = it }).also { it.init(scene) }
        stopping.open()
        assertTrue(frozen)
        scene.isRunning = false
        stopping.update(0f)
        assertFalse(stopping.isOpen)
        assertFalse(frozen)
    }

    @Test
    fun BareMarker_GetsTheStockScreenInPlay() {
        val level = Scene("Level").apply {
            isRunning = true
            addChild(GameObject("Game").addComponent(SkillTreeComponent()))
        }
        val bare = SkillTreeSystem(skills).also { it.init(level) }
        bare.open()
        assertTrue(bare.isOpen)
        assertTrue(bare.screen.orFail().isRuntimeOnly)
    }
}
