package com.pafoid.skate.templates.showcase

import com.pafoid.skate.engine.addComponent
import com.pafoid.skate.engine.assets.data.models.`3dModel`
import com.pafoid.skate.engine.assets.data.models.Material
import com.pafoid.skate.engine.assets.defaults.EngineDefaults
import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.components.RenderComponent
import com.pafoid.skate.engine.ecs.components.ScriptComponent
import com.pafoid.skate.engine.ecs.components.Transform
import com.pafoid.skate.engine.gameplay.camera.CameraCycle
import com.pafoid.skate.engine.input.ActionBinding
import com.pafoid.skate.engine.input.BindingNames
import com.pafoid.skate.engine.render.text.WorldTextComponent
import com.pafoid.skate.engine.ui.UiTextArgs
import org.joml.Vector3f
import org.joml.Vector4f

object ShowcaseBoards {

    const val SCRIPT = "ShowcaseSignKeys.lua"

    const val ACTIONS_PROPERTY = "actions"

    const val HALF_WIDTH = 1.25f
    const val HALF_HEIGHT = 0.36f
    const val TEXT_SIZE = 0.2f

    private const val HALF_DEPTH = 0.03f
    private const val FRONT_Z = 1.95f
    private const val FLOOR_GAP = 0.03f
    private const val TEXT_GAP = 0.02f

    private val BOARD_COLOR = Vector4f(0.95f, 0.9f, 0.7f, 1f)
    private val TEXT_COLOR = Vector4f(0.08f, 0.09f, 0.14f, 1f)

    val ACTIONS: Map<String, List<String>> = mapOf(
        "achievements" to listOf(
            FeatureShowcase.ACHIEVEMENTS_STAR_ACTION, FeatureShowcase.ACHIEVEMENTS_TROPHY_ACTION,
        ),
        "stats" to listOf(
            FeatureShowcase.STATS_SPEED_ACTION, FeatureShowcase.STATS_STRENGTH_ACTION,
            FeatureShowcase.STATS_CLEAR_ACTION,
        ),
        "quests" to listOf(
            FeatureShowcase.QUESTS_START_ACTION, FeatureShowcase.QUESTS_REPORT_ACTION,
            FeatureShowcase.QUESTS_FINISH_ACTION,
        ),
        "currency" to listOf(FeatureShowcase.CURRENCY_COIN_ACTION, FeatureShowcase.CURRENCY_BUY_ACTION),
        "coop" to emptyList(),
        "ratios" to listOf(CameraCycle.ACTION),
        "online" to listOf(FeatureShowcase.ONLINE_START_ACTION, FeatureShowcase.ONLINE_RUN_ACTION),
    )

    val STRING_KEYS = ACTIONS.keys.map(::key)

    fun key(area: String) = "showcase.board.$area"

    fun textName(area: String) = "[${labelOf(area)}] Sign text"

    fun sign(area: String, assets: String): List<GameObject> {
        val label = labelOf(area)
        fun at(z: Float) = ShowcaseLayout.center(area).add(0f, FLOOR_GAP + HALF_HEIGHT, z)
        val actions = ACTIONS.getValue(area)
        val text = GameObject(textName(area))
            .addComponent(Transform(at(FRONT_Z + HALF_DEPTH + TEXT_GAP)))
            .addComponent(
                WorldTextComponent(
                    key = key(area), args = actions.map(::defaultKey), size = TEXT_SIZE, color = Vector4f(TEXT_COLOR),
                ),
            )
        if (assets.isNotBlank() && actions.isNotEmpty()) {
            val properties = mutableMapOf(ACTIONS_PROPERTY to actions.joinToString(" "))
            text.addComponent(ScriptComponent(assets + "Scripts/" + SCRIPT, properties))
        }
        val board = box("[$label] Sign", at(FRONT_Z), Vector3f(HALF_WIDTH, HALF_HEIGHT, HALF_DEPTH), BOARD_COLOR)
        return listOf(board, text)
    }

    private fun labelOf(area: String) = FeatureShowcase.AREAS.first { it.key == area }.label

    private fun defaultKey(action: String): String {
        val own = FeatureShowcase.inputActions().actions.firstOrNull { it.id == action }
        return UiTextArgs.KEY_PREFIX + BindingNames.of(own?.defaults?.first() ?: ActionBinding.Key('C'.code)).key
    }

    private fun box(name: String, pos: Vector3f, half: Vector3f, color: Vector4f) = GameObject(name)
        .addComponent(Transform(pos, half))
        .addComponent(RenderComponent(`3dModel`(EngineDefaults.Models.CUBE), Material(baseColor = Vector4f(color))))
}
