package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.BoxCollider3D
import com.pafoid.skate.engine.ecs.components.CapsuleCollider3D
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.RigidBody3D
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.replay.ReplayComponent
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.ProjectAction
import com.pafoid.skate.engine.physics3d.BodyType
import com.pafoid.skate.engine.ui.UIButtonComponent
import com.pafoid.skate.engine.ui.UICanvasComponent
import com.pafoid.skate.engine.ui.UIElementComponent
import com.pafoid.skate.engine.ui.UIImageComponent
import com.pafoid.skate.engine.ui.UITextComponent
import com.pafoid.skate.engine.ui.UiScreenMatch
import org.joml.Vector3f
import org.joml.Vector4f

object ShowcaseReplay {

    const val AREA = "replay"
    const val SCRIPT = "ShowcaseReplay.lua"

    const val STATION = "[Replay] Station"
    const val BALL = "[Replay] Ball"
    const val BOX = "[Replay] Box "
    const val CANVAS = "[Replay] Panel canvas"
    const val STATUS = "ReplayStatus"
    const val THROW = "ReplayThrow"
    const val OPEN = "ReplayOpen"
    const val SAVE = "ReplaySave"
    const val CANCEL = "ReplayCancel"
    const val CLOSE = "ReplayClose"

    const val THROW_ACTION = "showcase.replay.throw"
    const val SAVE_ACTION = "showcase.replay.save"

    const val SECONDS = 20f

    private const val KEY_COMMA = 44
    private const val KEY_PERIOD = 46

    private const val BOTTOM_BOXES = 3
    private const val BOX_HALF = 0.35f
    private const val BOX_GAP = 0.05f
    private const val BOXES_Z = -1.8f
    private const val BALL_SCALE = 0.5f
    private const val BALL_RADIUS = 0.7f
    private const val BALL_MASS = 4f
    private const val BALL_Z = 3f

    private const val PANEL_WIDTH = 900f
    private const val PANEL_HEIGHT = 204f
    private const val PANEL_BOTTOM = -64f
    private const val PADDING = 20f
    private const val INNER_WIDTH = PANEL_WIDTH - 2 * PADDING
    private const val GAP = 8f
    private const val BUTTON_FONT = 20f
    private const val FONT = 24f

    private val BUTTONS = listOf(THROW to "throw", OPEN to "open", SAVE to "save", CANCEL to "cancel")

    val STRING_KEYS = (
        BUTTONS.map { it.second } + listOf(
            "title", "close", "hint", "ready", "progress", "preparing", "sound", "picture", "saving",
            "saved", "cancelled", "unsupported", "nospace", "failed",
        )
        ).map { "showcase.replay.$it" }

    fun recorder() = ReplayComponent(seconds = SECONDS, targetName = BALL)

    fun inputActions(): List<ProjectAction> = listOf(
        action(THROW_ACTION, "Replay: throw the ball", KEY_COMMA),
        action(SAVE_ACTION, "Replay: save a video", KEY_PERIOD),
    )

    private fun action(id: String, name: String, key: Int) =
        ProjectAction(id = id, name = name, category = "Showcase", defaults = listOf(ActionBinding.Key(key)))

    fun station(center: Vector3f, assets: String): List<GameObject> {
        fun at(x: Float, y: Float, z: Float) = Vector3f(center).add(x, y, z)
        val station = GameObject(STATION).addComponent(Transform(Vector3f(center)))
        if (assets.isNotBlank()) station.addComponent(ScriptComponent(assets + "Scripts/" + SCRIPT))
        val wall = shape(
            "[Replay] Wall", at(0f, 0.8f, -3.6f), Vector3f(3f, 0.8f, 0.15f), Vector4f(0.3f, 0.33f, 0.42f, 1f),
        )
            .addComponent(RigidBody3D(0f, BodyType.Static))
            .addComponent(BoxCollider3D(Vector3f(1f)))
        val ball = shape(
            BALL, at(0f, BALL_SCALE * BALL_RADIUS, BALL_Z), Vector3f(BALL_SCALE), Vector4f(0.95f, 0.35f, 0.2f, 1f),
            EngineDefaults.Models.SPHERE,
        )
            .addComponent(RigidBody3D(BALL_MASS))
            .addComponent(CapsuleCollider3D(BALL_RADIUS, 0.01f))
        return listOf(station, wall, ball) + boxes(::at)
    }

    private fun boxes(at: (Float, Float, Float) -> Vector3f): List<GameObject> {
        val spots = (0 until BOTTOM_BOXES).flatMap { row ->
            val count = BOTTOM_BOXES - row
            (0 until count).map { i ->
                at((i - (count - 1) / 2f) * (2 * BOX_HALF + BOX_GAP), BOX_HALF * (2 * row + 1), BOXES_Z)
            }
        }
        return spots.mapIndexed { i, spot ->
            shape("$BOX${i + 1}", spot, Vector3f(BOX_HALF), Vector4f(0.95f, 0.8f - 0.08f * i, 0.25f, 1f))
                .addComponent(RigidBody3D(1f))
                .addComponent(BoxCollider3D(Vector3f(1f)))
        }
    }

    private fun shape(
        name: String, pos: Vector3f, scale: Vector3f, color: Vector4f, model: String = EngineDefaults.Models.CUBE,
    ) = GameObject(name)
        .addComponent(Transform(pos, scale))
        .addComponent(RenderComponent(`3dModel`(model), Material(baseColor = color)))

    fun panel(): GameObject {
        val canvas = GameObject(CANVAS)
            .addComponent(
                UICanvasComponent(sortOrder = 40, visible = false).apply { screenMatch = UiScreenMatch.EXPAND },
            )
        val panel = GameObject("ReplayPanel")
            .addComponent(UIElementComponent().placed(0.5f, 1f, 0f, PANEL_BOTTOM, PANEL_WIDTH, PANEL_HEIGHT))
            .addComponent(UIImageComponent(tint = Vector4f(0.06f, 0.09f, 0.16f, 0.9f)))
        panel.addChild(text("ReplayTitle", "title", 12f, 34f))
        panel.addChild(button(CLOSE, "close", PANEL_WIDTH - PADDING - 120f, 12f, 120f))
        panel.addChild(text(STATUS, "ready", 64f, FONT))
        val width = (INNER_WIDTH - (BUTTONS.size - 1) * GAP) / BUTTONS.size
        BUTTONS.forEachIndexed { i, (name, key) ->
            panel.addChild(button(name, key, PADDING + i * (width + GAP), 104f, width))
        }
        panel.addChild(text("ReplayHint", "hint", 162f, BUTTON_FONT))
        return canvas.apply { addChild(panel) }
    }

    private fun button(name: String, key: String, x: Float, y: Float, width: Float) =
        node(name, x, y, width, 48f).addComponent(UIButtonComponent("showcase.replay.$key", fontSize = BUTTON_FONT))

    private fun text(name: String, key: String, y: Float, size: Float) =
        node(name, PADDING, y, INNER_WIDTH, size + 8f).addComponent(
            UITextComponent("showcase.replay.$key", listOf("0", ""), Vector4f(0.85f, 0.9f, 1f, 1f), size),
        )

    private fun node(name: String, x: Float, y: Float, width: Float, height: Float) =
        GameObject(name).addComponent(UIElementComponent().placed(0f, 0f, x, y, width, height))
}
