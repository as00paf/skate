package com.pafoid.skate.templates

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.Texture
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.items.ItemDef
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import com.pafoid.skate.engine.terrain.surface.SurfaceTypes
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.templates.FpsArenaTemplate.ArenaBox
import org.joml.Vector3f
import org.joml.Vector4f

internal class FpsRange(private val props: FpsArenaProps) {
    class Prop(val name: String, val prefab: String, val at: Vector3f, val build: (String, Vector3f) -> GameObject)

    private val target = { name: String, at: Vector3f -> props.target(name, at) }

    val respawning: List<Prop> = TARGETS.map { (metres, x) ->
        Prop(targetName(metres), "RangeTarget", Vector3f(x, 0f, metres.toFloat()), target)
    } + listOf(
        Prop(COVERED, "RangeTarget", Vector3f(COVER_X, 0f, COVER_Z + 1.6f), target),
        Prop("Range_Crate", "RangeCrate", Vector3f(8f, 0f, 8f), props::crate),
        Prop("Range_Glass", "RangeGlass", Vector3f(10f, 0f, 8f), props::glass),
        Prop("Range_Stone", "RangeStone", Vector3f(12f, 0f, 8f), props::stone),
        Prop("Range_Barrel", "RangeBarrel", Vector3f(13f, 0f, 20f), props::barrel),
    )

    val prefabs: List<WeaponPrefabs.WeaponPrefab> = respawning.distinctBy { it.prefab }.map { prop ->
        WeaponPrefabs.WeaponPrefab("fps.${prop.prefab}", path(prop.prefab)) { prop.build(prop.prefab, Vector3f()) }
    }

    fun ground(assetsPrefix: String): List<GameObject> = BOXES.map { FpsArenaTemplate.solid(it, assetsPrefix) }

    fun contents(assetsPrefix: String): List<GameObject> =
        respawning.map { it.build(it.name, it.at) } + panels(assetsPrefix) + ammo() + signs() + hud()

    private fun panels(assetsPrefix: String): List<GameObject> = PANELS.map { (surface, panel) ->
        GameObject(panelName(surface))
            .addComponent(Transform(Vector3f(panel.x, PANEL_HALF.y, PANEL_Z), Vector3f(PANEL_HALF)))
            .addComponent(panel.render(assetsPrefix, surface))
            .addComponent(RigidBody3D(0f, BodyType.Static))
            .addComponent(BoxCollider3D(Vector3f(1f)))
    }

    private fun ammo(): List<GameObject> = WeaponSamples.AMMO_ITEMS.mapIndexed { i, item ->
        val spot = Vector3f((i - (WeaponSamples.AMMO_ITEMS.size - 1) / 2f) * AMMO_STEP, 0.2f, AMMO_Z)
        val offer = WeaponSamples.Offer(ammoItem = item.id, ammoCount = refill(item))
        WeaponSamples.pickup("Range_${item.id}", spot, offer, AMMO_RESPAWN)
    }

    private fun signs(): List<GameObject> = TARGETS.map { (metres, x) ->
        sign("Sign_$metres", "fps.range.metres", listOf("$metres"), Vector3f(x, 2.35f, metres.toFloat()))
    } + PANELS.map { (surface, panel) ->
        sign("Sign_$surface", "fps.range.$surface", emptyList(), Vector3f(panel.x, 2.7f, PANEL_Z))
    }

    private fun sign(name: String, key: String, args: List<String>, at: Vector3f) = GameObject(name)
        .addComponent(Transform(at))
        .addComponent(
            WorldTextComponent(key, args, size = 0.45f, facing = WorldTextFacing.CAMERA, outline = 1f),
        )

    private fun hud() = GameObject("Hud").addComponent(UICanvasComponent()).also {
        val pale = Vector4f(0.85f, 0.95f, 1f, 1f)
        fun row(name: String, key: String, args: List<String>, y: Float, size: Float, color: Vector4f) =
            it.addChild(
                GameObject(name)
                    .addComponent(UIElementComponent().placed(0f, 0f, 40f, y, 1600f, size * 1.4f))
                    .addComponent(UITextComponent(key, args, color, size, alignX = 0f)),
            )
        row("RangeTitle", "fps.range.title", emptyList(), 30f, 44f, Vector4f(1f, 0.85f, 0.1f, 1f))
        row("RangeShots", "fps.range.shots", listOf("0"), 90f, 34f, Vector4f(1f))
        row("RangeDown", "fps.range.down", listOf("0"), 140f, 34f, Vector4f(1f))
        row("RangeHint", "fps.range.hint", emptyList(), 200f, 26f, pale)
        row("RangeWeapons", "fps.range.weapons", emptyList(), 240f, 26f, pale)
    }

    private class Panel(val x: Float, private val texture: String?) {
        fun render(assetsPrefix: String, surface: String): RenderComponent {
            if (texture == null) return FpsArenaLook.BRICK.render(assetsPrefix, PANEL_HALF)
            val material =
                Material(baseColorTexture = Texture(filePath = texture), roughnessFactor = 0.8f, surface = surface)
            return RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material)
        }
    }

    companion object {
        const val SCENE_NAME = "Range"
        const val SCRIPT_FILE = "range.kts"
        const val COVERED = "Range_Target_Cover"
        const val COVER = "Range_Cover"
        val START: Vector3f get() = Vector3f(0f, 0.05f, 0f)

        private const val HALF_WIDTH = 17f
        private const val BACK = -4f
        private const val END = 44f
        private const val WALL = 5f
        private const val THICK = 0.25f
        private const val COVER_X = 8f
        private const val COVER_Z = 16f
        private const val CLIMB_X = -15.25f
        private const val PANEL_Z = 7f
        private const val AMMO_Z = -2.6f
        private const val AMMO_STEP = 1.6f
        private const val AMMO_RESPAWN = 3f
        val PANEL_HALF = Vector3f(0.9f, 1.2f, 0.1f)

        val TARGETS: Map<Int, Float> = linkedMapOf(5 to -2.5f, 10 to 0f, 20 to 2.5f, 35 to 5f)

        private val PANELS: Map<String, Panel> = linkedMapOf(
            SurfaceTypes.WOOD.id to Panel(-5f, EngineDefaults.Textures.WOOD_TAN),
            SurfaceTypes.METAL.id to Panel(-7f, EngineDefaults.Textures.METAL),
            SurfaceTypes.CONCRETE.id to Panel(-9f, EngineDefaults.Textures.CONCRETE_SIMPLE),
            SurfaceTypes.BRICK.id to Panel(-11f, null),
        )

        val BOXES: List<ArenaBox> = run {
            val middle = (BACK + END) / 2f
            val length = (END - BACK) / 2f
            fun wall(name: String, x: Float, z: Float, halfX: Float, halfZ: Float) =
                ArenaBox(name, Vector3f(x, WALL / 2f, z), Vector3f(halfX, WALL / 2f, halfZ), FpsArenaLook.WALL)
            listOf(
                ArenaBox(
                    "Floor", Vector3f(0f, -0.5f, middle), Vector3f(HALF_WIDTH + THICK, 0.5f, length + THICK),
                    FpsArenaLook.FLOOR,
                ),
                ArenaBox("Line", Vector3f(0f, -0.495f, 1.5f), Vector3f(HALF_WIDTH, 0.5f, 0.06f), FpsArenaLook.LINE),
                wall("Wall_End", 0f, END + THICK, HALF_WIDTH + 2 * THICK, THICK),
                wall("Wall_Back", 0f, BACK - THICK, HALF_WIDTH + 2 * THICK, THICK),
                wall("Wall_Left", -HALF_WIDTH - THICK, middle, THICK, length),
                wall("Wall_Right", HALF_WIDTH + THICK, middle, THICK, length),
                ArenaBox(COVER, Vector3f(COVER_X, 1.1f, COVER_Z), Vector3f(1.5f, 1.1f, 0.2f), FpsArenaLook.PLAIN),
                ArenaBox("Range_Block", Vector3f(CLIMB_X, 0.55f, 8f), Vector3f(1.75f, 0.55f, 0.3f), FpsArenaLook.PLAIN),
                ArenaBox("Range_Ledge", Vector3f(CLIMB_X, 1.25f, 17f), Vector3f(1.75f, 1.25f, 2f), FpsArenaLook.PLAIN),
            )
        }

        val PREFABS: List<String> =
            listOf("RangeTarget", "RangeCrate", "RangeGlass", "RangeStone", "RangeBarrel").map(::path)

        val STRINGS: Map<String, TemplateText> = linkedMapOf(
            "fps.range.title" to TemplateText("Target range", "Stand de tir"),
            "fps.range.shots" to TemplateText("Shots  %s", "Tirs  %s"),
            "fps.range.down" to TemplateText("Broken  %s", "Détruits  %s"),
            "fps.range.hint" to TemplateText(
                "{action:${FpsArenaTemplate.RANGE_ACTION}}   back to the arena",
                "{action:${FpsArenaTemplate.RANGE_ACTION}}   retour à l'arène",
            ),
            "fps.range.weapons" to TemplateText(
                "{action:${FpsArenaTemplate.NEXT_ACTION}}   next weapon (you carry all twelve; ammo is behind you)",
                "{action:${FpsArenaTemplate.NEXT_ACTION}}   arme suivante (vous avez les douze ; munitions derrière)",
            ),
            "fps.range.metres" to TemplateText("%s m", "%s m"),
            "fps.range.wood" to TemplateText("Wood", "Bois"),
            "fps.range.metal" to TemplateText("Metal", "Métal"),
            "fps.range.concrete" to TemplateText("Concrete", "Béton"),
            "fps.range.brick" to TemplateText("Brick", "Brique"),
        )

        fun targetName(metres: Int) = "Range_Target_$metres"

        fun panelName(surface: String) = "Range_Panel_$surface"

        private fun path(prefab: String) = "Assets/Prefabs/$prefab.prefab"

        private fun refill(item: ItemDef) = (item.maxStack / 2).coerceAtLeast(1)
    }
}
