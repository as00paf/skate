package com.pafoid.skate.engine.ui

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.core.EventSystem
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.InventoryComponent
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.ecs.components.WeaponHolderComponent
import com.pafoid.skate.engine.ecs.systems.CombatSystem
import com.pafoid.skate.engine.ecs.systems.WeaponSystem
import com.pafoid.skate.engine.gameplay.items.ItemDatabase
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.gameplay.weapons.WeaponDefinition
import com.pafoid.skate.engine.gameplay.weapons.WeaponLibrary
import com.pafoid.skate.engine.gameplay.weapons.WeaponSet
import com.pafoid.skate.engine.physics3d.ColliderShape
import com.pafoid.skate.engine.physics3d.IPhysicsBody3D
import com.pafoid.skate.engine.physics3d.PhysicsHit
import com.pafoid.skate.engine.physics3d.ScenePhysicsQueries
import com.pafoid.skate.engine.requireComponent
import com.pafoid.skate.testing.orFail
import org.joml.Quaternionf
import org.joml.Vector3f
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WeaponUiTest {
    private class EmptyWorld : ScenePhysicsQueries {
        override fun raycast(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            null as PhysicsHit?

        override fun raycastAll(from: Vector3f, to: Vector3f, layerMask: Int, excludeBody: IPhysicsBody3D?) =
            emptyList<PhysicsHit>()

        override fun shapeCast(
            shape: ColliderShape,
            from: Vector3f,
            to: Vector3f,
            layerMask: Int,
            excludeBody: IPhysicsBody3D?,
        ): PhysicsHit? = null

        override fun overlap(
            shape: ColliderShape,
            position: Vector3f,
            rotation: Quaternionf,
            layerMask: Int,
            excludeBody: IPhysicsBody3D?,
        ) = emptyList<GameObject>()
    }

    private val events = EventSystem()
    private val scene = Scene("fps")
    private val library = WeaponLibrary().also {
        it.define(
            WeaponSet(
                listOf(
                    WeaponDefinition(
                        "pistol", nameKey = "weapon.pistol", ammoType = "ammo", magazineSize = 3, spreadDeg = 2f,
                        reloadSeconds = 1f, drawSeconds = 0f,
                    ),
                    WeaponDefinition("flare", ammoType = "", magazineSize = 2, drawSeconds = 0f),
                ),
            ),
        )
    }
    private val items = ItemDatabase().also { it.register(ItemDef("ammo", maxStack = 50)) }
    private val queries = EmptyWorld()
    private val weapons = WeaponSystem(events, { queries }, library, CombatSystem(events) { queries })
    private val ui = WeaponUiSystem(events)

    private fun player(vararg ids: String): WeaponHolderComponent {
        val go = GameObject("Player").addComponent(Transform()).addComponent(PlayerController())
            .addComponent(WeaponHolderComponent(ids.toMutableList())).addComponent(InventoryComponent(4))
        go.requireComponent<InventoryComponent>().inventory.add(items["ammo"].orFail(), 7)
        scene.addChild(go)
        return go.requireComponent()
    }

    private fun start() {
        listOf(weapons, ui).forEach { it.init(scene) }
        scene.isRunning = true
    }

    private fun step(dt: Float = 0.1f) {
        weapons.update(dt)
        ui.update(dt)
    }

    private fun text(name: String) = scene.findByTag(AmmoWidget.NAME).single().children.first { it.name == name }
        .requireComponent<UITextComponent>()

    @Test
    fun AmmoWidget_FollowsMagazineAndReserveThroughShotsAndReload() {
        val holder = player("pistol")
        start()
        step()
        assertEquals(listOf("3", "7"), text(AmmoWidget.AMMO_TEXT).args)
        assertEquals("weapon.pistol", text(AmmoWidget.NAME_TEXT).key)

        holder.requestFire()
        step()
        assertEquals(listOf("2", "7"), text(AmmoWidget.AMMO_TEXT).args)

        holder.requestReload()
        step()
        val bar = scene.findByTag(AmmoWidget.NAME).single().children.first { it.name == AmmoWidget.RELOAD_BAR }
        assertTrue(bar.requireComponent<UIElementComponent>().shown)
        repeat(12) { step() }
        assertFalse(bar.requireComponent<UIElementComponent>().shown)
        assertEquals(listOf("3", "6"), text(AmmoWidget.AMMO_TEXT).args)
    }

    @Test
    fun AmmoWidget_ShowsNoReserveForAmmolessWeaponAndHidesWithoutWeapon() {
        val holder = player("flare")
        start()
        step()
        assertEquals(WeaponUiKeys.AMMO_INFINITE, text(AmmoWidget.AMMO_TEXT).key)
        assertEquals(listOf("2"), text(AmmoWidget.AMMO_TEXT).args)

        holder.weapons.clear()
        step()
        assertFalse(scene.findByTag(AmmoWidget.NAME).single().requireComponent<UICanvasComponent>().shown)
        assertFalse(scene.findByTag(CrosshairWidget.NAME).single().requireComponent<UICanvasComponent>().shown)
    }

    @Test
    fun Crosshair_WidensWithSpreadAndKicksOpenAfterAShot() {
        val holder = player("pistol")
        start()
        step()
        val right = scene.findByTag(CrosshairWidget.NAME).single().children.first { it.name == "Right" }
            .requireComponent<UIElementComponent>()
        assertEquals(CrosshairLayout.tickOffset(CrosshairLayout.gap(2f, 0f)), right.x, 0.001f)

        holder.requestFire()
        step(0.01f)
        assertTrue(right.x > CrosshairLayout.tickOffset(CrosshairLayout.gap(2f, 0f)))
        step(1f)
        assertEquals(CrosshairLayout.tickOffset(CrosshairLayout.gap(2f, 0f)), right.x, 0.001f)
    }

    @Test
    fun GeneratedWidgets_AreNeverSaved() {
        player("pistol")
        start()
        step()
        assertTrue(scene.findByTag(AmmoWidget.NAME).single().isRuntimeOnly)
        assertTrue(scene.findByTag(CrosshairWidget.NAME).single().isRuntimeOnly)
    }

    @Test
    fun AuthoredWidget_KeepsItsSavedVisibility_WhileTheSystemHidesAndShowsIt() {
        val widget = AmmoWidget.create()
        val canvas = widget.requireComponent<UICanvasComponent>().apply { visible = true }
        scene.addChild(widget)
        val holder = player("pistol")
        listOf(weapons, ui).forEach { it.init(scene) }
        ui.update(0.1f)
        assertTrue(canvas.shown, "outside Play the widget shows as authored")

        scene.isRunning = true
        holder.weapons.clear()
        step()
        assertFalse(canvas.shown)
        assertTrue(UiTree.elements(widget).isEmpty())
        assertTrue(canvas.visible)

        canvas.visible = false
        holder.weapons.add("pistol")
        step()
        assertTrue(canvas.shown, "a scene saved with the widget hidden still shows it in Play")
        assertFalse(canvas.visible)
    }

    @Test
    fun CrosshairLayout_GapGrowsWithSpreadAndKick() {
        assertEquals(CrosshairLayout.BASE_GAP, CrosshairLayout.gap(0f, 0f))
        assertTrue(CrosshairLayout.gap(3f, 0f) > CrosshairLayout.gap(1f, 0f))
        assertEquals(CrosshairLayout.BASE_GAP + CrosshairLayout.KICK_GAP, CrosshairLayout.gap(-1f, 5f))
    }
}
