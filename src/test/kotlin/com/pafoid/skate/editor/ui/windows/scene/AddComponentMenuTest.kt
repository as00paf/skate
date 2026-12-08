package com.pafoid.skate.editor.ui.windows.scene

import com.pafoid.skate.engine.ecs.components.ComponentType
import com.pafoid.skate.engine.ecs.components.InputStateComponent
import com.pafoid.skate.engine.ecs.components.NativeScriptComponent
import com.pafoid.skate.editor.imgui.ImGuiStyleManager
import com.pafoid.skate.editor.imgui.MImGui
import com.pafoid.skate.editor.imgui.loadFonts
import com.pafoid.skate.editor.systems.UndoRedoManager
import com.pafoid.skate.editor.ui.handlers.ViewportActionHandler
import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.Assets
import com.pafoid.skate.engine.core.Engine
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.core.LoggerService
import com.pafoid.skate.engine.core.StringManager
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.EnvironmentComponent
import com.pafoid.skate.engine.ecs.components.GameComponents
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIMapComponent
import com.pafoid.skate.engine.ui.UIMapMarkerComponent
import com.pafoid.skate.game.player.SkateComboComponent
import com.pafoid.skate.game.player.SkateGameplay
import com.pafoid.skate.game.player.SkateStateComponent
import com.pafoid.skate.game.player.SkateTrickInputComponent
import imgui.ImGui
import imgui.assertion.ImAssertCallback
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** EDT-124: the Add Component menu lists the game's registered components by translated name and adds them with undo. */
class AddComponentMenuTest {

    private val logger = LoggerService().apply { consoleSink = { _, _ -> } }
    private val strings = StringManager(logger, "en").apply { assertTrue(loadStrings(Assets.Strings.EDITOR_STRINGS)) }

    init {
        // As the skate game does at startup (GPL-40e).
        SkateGameplay.register()
    }

    @AfterEach
    fun teardown() {
        MImGui.strings = null
    }

    // --- the menu's list ---

    @Test
    fun EveryEntry_HasAnEnglishAndFrenchName() {
        val entries = AddableComponents.all()
        assertTrue(entries.size >= 60, "engine and game components: ${entries.size}")
        for (locale in listOf("en", "fr")) {
            strings.setLocale(locale)
            val missing = entries.map { it.nameKey }.filterNot { strings.hasString(it) }
            assertEquals(emptyList<String>(), missing, "names missing in $locale")
        }
        assertEquals("État du skate", strings.getString(AddableComponents.all().single { it.type == SkateStateComponent::class }.nameKey))
    }

    @Test
    fun Menu_ListsTheGameComponents_SkipsPresentOnes_AndKeepsSceneComponentsOnTheScene() {
        val skater = GameObject("Skater").addComponent(Transform())
        val rows = AddableComponents.menu(skater, "", strings::getString).associate { it.first.type to it.second }
        assertEquals("Skate State", rows[SkateStateComponent::class])
        assertEquals("Skate Combo", rows[SkateComboComponent::class])
        assertEquals("Skate Trick Input", rows[SkateTrickInputComponent::class])
        assertEquals("Rigid Body", rows[RigidBody3D::class])
        assertFalse(Transform::class in rows, "already on the object")
        assertFalse(EnvironmentComponent::class in rows, "scene components only on the scene")

        val onScene = AddableComponents.menu(Scene("s"), "", strings::getString).map { it.first.type }
        assertTrue(EnvironmentComponent::class in onScene)
        assertFalse(SkateStateComponent::class in onScene)

        assertEquals(listOf(SkateStateComponent::class), AddableComponents.menu(skater, "skate st", strings::getString).map { it.first.type }, "filter by shown name")
        assertEquals(listOf(SkateStateComponent::class), AddableComponents.menu(skater, "SkateStateComp", strings::getString).map { it.first.type }, "or by class")
        assertTrue(GameComponents.isRegistered(SkateStateComponent::class))
    }

    @Test
    fun Menu_DoesNotOfferCodeOnlyComponents() {
        // ECS-24 (EDT-106 Q2): a native script's callbacks are code and the input state is written by the input system.
        val obj = GameObject("Box").addComponent(Transform())
        val offered = AddableComponents.menu(obj, "", strings::getString).map { it.first.type } +
            AddableComponents.menu(Scene("s"), "", strings::getString).map { it.first.type }
        assertFalse(NativeScriptComponent::class in offered)
        assertFalse(InputStateComponent::class in offered)
        assertTrue(AddableComponents.menu(obj, "NativeScript", strings::getString).isEmpty())
        assertTrue(AddableComponents.all().none { it.type == NativeScriptComponent::class || it.type == InputStateComponent::class })
        assertFalse(ComponentType.NATIVE_SCRIPT.addable)
    }

    @Test
    fun Menu_OffersTheMapAndMapMarker_OnAUiObject_AndCreatesThem() {
        val ui = GameObject("Panel").addComponent(Transform()).addComponent(UIElementComponent())
        val rows = AddableComponents.menu(ui, "", strings::getString).associate { it.first.type to it.second }
        assertEquals("UI Map", rows[UIMapComponent::class])
        assertEquals("UI Map Marker", rows[UIMapMarkerComponent::class])
        val all = AddableComponents.all()
        assertTrue(all.single { it.type == UIMapComponent::class }.create() is UIMapComponent)
        assertTrue(all.single { it.type == UIMapMarkerComponent::class }.create() is UIMapMarkerComponent)
        strings.setLocale("fr")
        assertEquals("Carte d'interface", strings.getString(AddableComponent.nameKey(UIMapComponent::class)))
        strings.setLocale("en")
    }

    // --- EDT-109: groups and search in both languages ---

    private fun targetFor(entry: AddableComponent): GameObject = if (AddableComponents.fits(entry.type, Scene("s"))) Scene("s") else GameObject("o")

    @Test
    fun EveryEntry_IsInATranslatedGroup_AndIsFoundByItsTranslatedName_InEnglishAndFrench() {
        val entries = AddableComponents.all()
        try {
            for (locale in listOf("en", "fr")) {
                strings.setLocale(locale)
                val unnamedGroups = ComponentCategory.entries.map { it.nameKey }.filterNot { strings.hasString(it) }
                assertEquals(emptyList<String>(), unnamedGroups, "group names missing in $locale")
                for (entry in entries) {
                    val name = strings.getString(entry.nameKey)
                    val groups = AddableComponents.grouped(targetFor(entry), name, strings::getString)
                    val group = groups.firstOrNull { (_, rows) -> rows.any { it.first.type == entry.type } }
                    assertNotNull(group, "$locale: searching \"$name\" finds ${entry.type.java.simpleName}")
                    assertEquals(strings.getString(entry.category.nameKey), group!!.first, "$locale: ${entry.type.java.simpleName} under its group")
                }
            }
        } finally {
            strings.setLocale("en")
        }
    }

    @Test
    fun EngineComponents_HaveTheirOwnGroups_GameComponentsGoInGame() {
        val byType = AddableComponents.all().associateBy { it.type }
        assertEquals(ComponentCategory.PHYSICS, byType.getValue(RigidBody3D::class).category)
        assertEquals(ComponentCategory.GENERAL, byType.getValue(Transform::class).category)
        assertEquals(ComponentCategory.UI, byType.getValue(UIMapComponent::class).category)
        assertEquals(ComponentCategory.SCENE, byType.getValue(EnvironmentComponent::class).category)
        assertEquals(ComponentCategory.GAME, byType.getValue(SkateStateComponent::class).category)
        assertTrue(AddableComponents.all().filter { it.category == ComponentCategory.GAME }.all { GameComponents.isRegistered(it.type) },
            "only registered game components are in Game")
    }

    /** EDT-155: the GPL-50 merge's types: vault and climb and trail stamps are gameplay, a warp target is animation. */
    @Test
    fun TraversalWarpTargetAndTrailWriter_AreInTheirGroups_AndOffered() {
        val expected = mapOf(
            ComponentType.TRAVERSAL to ComponentCategory.GAMEPLAY,
            ComponentType.TRAIL_WRITER to ComponentCategory.GAMEPLAY,
            ComponentType.WARP_TARGET to ComponentCategory.ANIMATION,
        )
        val byType = AddableComponents.all().associateBy { it.type }
        for ((type, category) in expected) {
            assertEquals(category, ComponentCategory.of(type), "$type")
            val sample = type.instantiate()!!
            assertEquals(category, byType.getValue(sample::class).category, "$type in the menu")
            for (locale in listOf("en", "fr")) {
                strings.setLocale(locale)
                assertFalse(strings.getString(byType.getValue(sample::class).nameKey).startsWith("!!"), "$locale name of $type")
            }
        }
        strings.setLocale("en")
    }

    @Test
    fun Menu_IsInGroupOrder_AndSearchIgnoresAccents_AndMatchesTheGroup() {
        val rows = AddableComponents.menu(GameObject("o"), "", strings::getString)
        assertEquals(rows.map { it.first.category.ordinal }.sorted(), rows.map { it.first.category.ordinal }, "grouped in menu order")
        val groups = AddableComponents.grouped(GameObject("o"), "", strings::getString).map { it.first }
        assertEquals(groups.distinct(), groups, "each group once")

        strings.setLocale("fr")
        try {
            assertEquals(listOf(SkateStateComponent::class), AddableComponents.menu(GameObject("o"), "etat du skate", strings::getString).map { it.first.type }, "accents ignored")
            val physics = AddableComponents.menu(GameObject("o"), "physique", strings::getString).map { it.first.type }
            assertTrue(RigidBody3D::class in physics, "the group's name finds its components: $physics")
            assertTrue(AddableComponents.grouped(GameObject("o"), "zzz no such thing", strings::getString).isEmpty())
        } finally {
            strings.setLocale("en")
        }
    }

    // --- the human's path: select the skater, open Add Component, click Skate State, undo ---

    @Test
    fun AddingSkateStateFromTheMenu_AddsIt_AndUndoRemovesIt() {
        val asserts = mutableListOf<String>()
        val events = EventSystem()
        val undo = UndoRedoManager(events, logger)
        val scene = Scene("main")
        val skater = GameObject("Skater").addComponent(Transform())
        scene.addChild(skater)
        scene.selectedGameObject = skater
        val engine = mockk<Engine>(relaxed = true) {
            every { stringManager } returns strings
            every { eventSystem } returns events
            every { logger } returns this@AddComponentMenuTest.logger
            every { sceneManager.currentScene } returns scene
        }
        ViewportActionHandler(engine, undo, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true)).init()
        val window = PropertiesWindow(engine)

        MImGui.strings = strings
        ImGui.createContext()
        ImGui.setAssertCallback(object : ImAssertCallback() {
            override fun imAssertCallback(assertion: String, line: Int, file: String) {
                asserts += "$assertion ($file:$line)"
            }
        })
        try {
            val io = ImGui.getIO()
            io.iniFilename = null
            io.loadFonts(javaClass.getResourceAsStream(Assets.Fonts.FONTS_FILE)!!.readAllBytes())
            io.setDisplaySize(1280f, 1000f)
            io.deltaTime = 1f / 60f
            ImGuiStyleManager.invalidate()
            ImGuiStyleManager.sync("dark")
            fun frame() {
                ImGui.newFrame()
                ImGui.setNextWindowPos(20f, 20f)
                ImGui.setNextWindowSize(480f, 940f)
                window.imgui()
                ImGui.render()
            }
            fun click(rect: FloatArray) {
                io.addMousePosEvent((rect[0] + rect[2]) / 2f, (rect[1] + rect[3]) / 2f)
                frame()
                io.addMouseButtonEvent(0, true)
                frame()
                io.addMouseButtonEvent(0, false)
                frame()
            }

            repeat(2) { frame() }
            val add = window.lastAddButton
            assertNotNull(add, "the Add Component button is drawn")
            click(add!!)
            frame()
            // EDT-109: the components are in group submenus; the skater's state is under Game.
            val game = window.lastAddGroups["Game"]
            assertNotNull(game, "the open menu lists its groups: ${window.lastAddGroups.keys}")
            io.addMousePosEvent((game!!.rect[0] + game.rect[2]) / 2f, (game.rect[1] + game.rect[3]) / 2f)
            repeat(30) { frame() }
            val row = window.lastAddMenu["SkateStateComponent"]
            assertNotNull(row, "the open menu lists the skater's state: ${window.lastAddMenu.keys}")
            assertEquals("Skate State", row!!.name, "by its translated name")
            click(row.rect)
            frame()
        } finally {
            ImGui.destroyContext()
        }

        assertTrue(asserts.isEmpty(), "ImGui asserts: $asserts")
        assertNotNull(skater.getComponent<SkateStateComponent>(), "the click added it")
        assertEquals(1, undo.getUndoCount(), "one undo step")
        undo.undo()
        assertNull(skater.getComponent<SkateStateComponent>(), "undo removes it")
    }
}
