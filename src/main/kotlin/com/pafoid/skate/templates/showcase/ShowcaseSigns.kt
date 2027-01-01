package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.AlphaMode
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.render.text.WorldTextFacing
import org.joml.Vector3f
import org.joml.Vector4f

object ShowcaseSigns {

    const val AREA = "worldtext"
    const val FLOOR_TEXT = "[World text] Floor text"
    const val FIXED_SIGN = "[World text] Fixed sign"
    const val CAMERA_SIGN = "[World text] Camera-facing sign"
    const val GLASS_SIGN = "[World text] Sign behind glass"
    const val GLASS = "[World text] Glass"
    const val OUTLINED_SIGN = "[World text] Outlined sign"
    const val SCRIPT_BOARD = "[World text] Script board"
    const val SCRIPT_SIGN = "[World text] Script sign"
    const val SCRIPT = "ShowcaseSign.lua"

    const val LABEL_SIZE = 0.8f
    private const val LABEL_GAP = 0.1f
    private const val LABEL_LIFT = 0.005f
    private const val LABEL_OUTLINE = 0.6f

    private val CLEAR_OF_PROPS = mapOf(
        "animation" to Vector3f(5.6f, 0f, 5.4f), "nature" to Vector3f(-3f, 0f, 0f), "vehicle" to Vector3f(0f, 0f, 2.4f),
    )

    private const val PAD_TOP = 0.025f
    private const val BACK_ROW_Z = -3f
    private const val BACK_ROW_Y = 1.3f
    private const val BACK_ROW_X = 3.5f
    private const val SCRIPT_ROW_Y = 2.2f
    private const val BOARD_HALF_DEPTH = 0.05f
    private const val TEXT_GAP = 0.02f
    private const val STRIPE_HALF_WIDTH = 0.45f

    private val STRIPES = listOf(
        Vector4f(0.95f, 0.95f, 0.9f, 1f), Vector4f(0.85f, 0.25f, 0.2f, 1f),
        Vector4f(0.95f, 0.8f, 0.2f, 1f), Vector4f(0.2f, 0.4f, 0.85f, 1f),
    )

    fun key(area: String) = "showcase.sign.$area"

    val STRING_KEYS = listOf("floor", "fixed", "camera", "glass", "outlined", "script").map { "showcase.worldtext.$it" }

    fun labelName(area: FeatureShowcase.Area) = "[${area.label}] Floor label"

    fun floorLabel(area: FeatureShowcase.Area): GameObject {
        val z = area.size.z + LABEL_GAP + LABEL_SIZE / 2f
        val pos = Vector3f(area.center).add(0f, LABEL_LIFT, z).add(CLEAR_OF_PROPS[area.key] ?: Vector3f())
        return text(
            labelName(area), key(area.key), pos, LABEL_SIZE,
            WorldTextFacing.FLOOR, LABEL_OUTLINE,
        )
    }

    fun demo(center: Vector3f, scriptPath: String?): List<GameObject> {
        fun at(x: Float, y: Float, z: Float) = Vector3f(center).add(x, y, z)
        val textZ = BACK_ROW_Z + BOARD_HALF_DEPTH + TEXT_GAP
        val stripes = STRIPES.mapIndexed { i, color ->
            val x = BACK_ROW_X + (2 * i + 1 - STRIPES.size) * STRIPE_HALF_WIDTH
            box(
                "[World text] Stripe ${i + 1}", at(x, BACK_ROW_Y, BACK_ROW_Z),
                Vector3f(STRIPE_HALF_WIDTH, 0.55f, BOARD_HALF_DEPTH), Material(baseColor = Vector4f(color)),
            )
        }
        val glass = Material(
            baseColor = Vector4f(0.4f, 0.75f, 0.9f, 0.35f), roughnessFactor = 0.05f, alphaMode = AlphaMode.BLEND,
        )
        val dark = Material(baseColor = Vector4f(0.12f, 0.2f, 0.3f, 1f))
        return listOf(
            text(FLOOR_TEXT, "showcase.worldtext.floor", at(-3f, PAD_TOP, 2f), 0.7f, WorldTextFacing.FLOOR, yaw = 20f),
            box(
                "[World text] Board", at(-BACK_ROW_X, BACK_ROW_Y, BACK_ROW_Z),
                Vector3f(1.8f, 0.55f, BOARD_HALF_DEPTH), dark,
            ),
            text(FIXED_SIGN, "showcase.worldtext.fixed", at(-BACK_ROW_X, BACK_ROW_Y, textZ), 0.5f),
            box(SCRIPT_BOARD, at(-BACK_ROW_X, SCRIPT_ROW_Y, BACK_ROW_Z), Vector3f(1.8f, 0.3f, BOARD_HALF_DEPTH), dark),
            scriptSign(at(-BACK_ROW_X, SCRIPT_ROW_Y, textZ), scriptPath),
            box(
                "[World text] Post", at(0f, 0.8f, -1f), Vector3f(0.05f, 0.8f, 0.05f),
                Material(baseColor = Vector4f(0.35f, 0.3f, 0.25f, 1f)),
            ),
            text(CAMERA_SIGN, "showcase.worldtext.camera", at(0f, 2f, -1f), 0.5f, WorldTextFacing.CAMERA),
            text(GLASS_SIGN, "showcase.worldtext.glass", at(3f, 0.9f, 1.2f), 0.45f),
            box(GLASS, at(3f, 0.9f, 1.8f), Vector3f(2f, 0.9f, 0.03f), glass),
        ) + stripes + text(
            OUTLINED_SIGN, "showcase.worldtext.outlined", at(BACK_ROW_X, BACK_ROW_Y, textZ), 0.6f, outline = 1f,
        )
    }

    private fun scriptSign(pos: Vector3f, scriptPath: String?): GameObject {
        val sign = text(SCRIPT_SIGN, "showcase.worldtext.script", pos, 0.4f)
        sign.getComponent<WorldTextComponent>()?.args = listOf("0")
        return if (scriptPath == null) sign else sign.addComponent(ScriptComponent(scriptPath))
    }

    @Suppress("LongParameterList")
    private fun text(
        name: String, key: String, pos: Vector3f, size: Float,
        facing: WorldTextFacing = WorldTextFacing.TRANSFORM, outline: Float = 0f, yaw: Float = 0f,
    ) = GameObject(name)
        .addComponent(Transform(pos, rotation = Vector3f(0f, yaw, 0f)))
        .addComponent(WorldTextComponent(key = key, size = size, facing = facing, outline = outline))

    private fun box(name: String, pos: Vector3f, half: Vector3f, material: Material) = GameObject(name)
        .addComponent(Transform(pos, half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), material, castShadow = false))
}
