package com.pafoid.skate.engine.gameplay.skate.customize

import com.pafoid.skate.engine.ecs.GameObject
import com.pafoid.skate.engine.ecs.Scene
import com.pafoid.skate.engine.ecs.components.PlayerController
import com.pafoid.skate.engine.ecs.components.SkateStateComponent
import com.pafoid.skate.engine.gameplay.skate.items.SkateItems
import com.pafoid.skate.engine.gameplay.skate.prefabs.SkateboardShape
import com.pafoid.skate.engine.getComponent
import com.pafoid.skate.engine.ui.GameOption
import org.joml.Vector3f

/** What the player picked for one outfit slot; a slot without a pick keeps the scene's item. */
sealed interface Outfit {
    /** Nothing worn in the slot. */
    data object Bare : Outfit

    data class Item(val itemId: String) : Outfit
}

/**
 * The player's skater look on top of the scene: per equipment slot an [Outfit], and the board's linear colours per
 * part. A slot or part not in the maps keeps what the scene has.
 */
data class SkateLook(
    val outfit: Map<String, Outfit> = emptyMap(),
    val board: Map<SkateboardShape.Part, Vector3f> = emptyMap(),
) {
    companion object {
        val DEFAULT = SkateLook()
    }
}

/** One choice of a customization slot: its saved id and the value it applies (null: keep the scene's). */
data class LookChoice<T>(val id: String, val value: T?)

/** An equipment slot of the skater the player can dress, and the items offered for it. */
data class OutfitSlot(val optionId: String, val slot: String, val items: List<String>)

/** A recolourable part of the board and its colours (linear RGB); the first choice is the board's own. */
data class BoardSlot(val optionId: String, val part: SkateboardShape.Part, val colors: List<LookChoice<Vector3f>>)

/**
 * The skater and board customization the player picks in the pause menu (one Customize row over a scene with a player
 * skater), saved in the game settings like the camera settings and applied by [SkateCustomizationSystem] while the
 * game runs. The outfit slots dress the skater's [com.pafoid.skate.engine.ecs.components.EquipmentComponent]; the
 * board slots recolour the deck art, trucks and wheels of the board the skater rides.
 */
object SkateCustomization {
    @Volatile
    var current: SkateLook = SkateLook.DEFAULT
        private set

    const val GROUP = "customize"
    const val SCENE_CHOICE = "scene"
    const val BARE_CHOICE = "none"

    const val HEAD_SLOT = "HEAD"
    const val EYES_SLOT = "EYES"
    const val TORSO_SLOT = "TORSO"

    val OUTFIT_SLOTS = listOf(
        OutfitSlot("customize.head", HEAD_SLOT, listOf(SkateItems.HAT)),
        OutfitSlot("customize.eyes", EYES_SLOT, listOf(SkateItems.GLASSES)),
        OutfitSlot("customize.torso", TORSO_SLOT, listOf(SkateItems.JACKET)),
    )

    val BOARD_SLOTS = listOf(
        BoardSlot(
            "customize.deck", SkateboardShape.Part.ART,
            listOf(
                LookChoice("classic", null), LookChoice("blue", Vector3f(0.02f, 0.1f, 0.55f)),
                LookChoice("green", Vector3f(0.05f, 0.4f, 0.08f)), LookChoice("black", Vector3f(0.02f, 0.02f, 0.025f)),
                LookChoice("pink", Vector3f(0.8f, 0.12f, 0.35f)),
            ),
        ),
        BoardSlot(
            "customize.trucks", SkateboardShape.Part.TRUCKS,
            listOf(
                LookChoice("silver", null), LookChoice("black", Vector3f(0.03f, 0.03f, 0.035f)),
                LookChoice("gold", Vector3f(0.75f, 0.5f, 0.12f)),
            ),
        ),
        BoardSlot(
            "customize.wheels", SkateboardShape.Part.WHEELS,
            listOf(
                LookChoice("cream", null), LookChoice("white", Vector3f(0.9f, 0.9f, 0.9f)),
                LookChoice("red", Vector3f(0.7f, 0.04f, 0.03f)), LookChoice("blue", Vector3f(0.05f, 0.2f, 0.75f)),
            ),
        ),
    )

    val OPTION_IDS: List<String> = OUTFIT_SLOTS.map { it.optionId } + BOARD_SLOTS.map { it.optionId }

    /** Back to the scene's look (tests, a closed project). */
    fun reset() {
        current = SkateLook.DEFAULT
    }

    fun options(): List<GameOption> = OUTFIT_SLOTS.map(::outfitOption) + BOARD_SLOTS.map(::boardOption)

    private fun outfitOption(slot: OutfitSlot): GameOption = option(
        slot.optionId, listOf(SCENE_CHOICE, BARE_CHOICE) + slot.items,
    ) { value ->
        val outfit = when (value) {
            SCENE_CHOICE -> null
            BARE_CHOICE -> Outfit.Bare
            else -> Outfit.Item(value)
        }
        current = current.copy(outfit = current.outfit.with(slot.slot, outfit))
    }

    private fun boardOption(slot: BoardSlot): GameOption = option(slot.optionId, slot.colors.map { it.id }) { value ->
        val color = slot.colors.firstOrNull { it.id == value }?.value
        current = current.copy(board = current.board.with(slot.part, color?.let(::Vector3f)))
    }

    private fun option(id: String, values: List<String>, set: (String) -> Unit): GameOption = GameOption(
        id = id,
        values = values,
        default = values.first(),
        labelKey = { value -> "$id.${value.takeIf { it in values } ?: values.first()}" },
        apply = { value -> set(value.takeIf { it in values } ?: values.first()) },
    ).also {
        it.shownIn = ::hasPlayerSkater
        it.group = GROUP
    }

    private fun <K, V> Map<K, V>.with(key: K, value: V?): Map<K, V> =
        if (value == null) this - key else this + (key to value)

    /** True when [scene] has a skater the player controls: a game without one gets no Customize row. */
    fun hasPlayerSkater(scene: Scene): Boolean = hasPlayerSkaterIn(scene)

    private fun hasPlayerSkaterIn(node: GameObject): Boolean =
        isPlayerSkater(node) || node.children.any(::hasPlayerSkaterIn)

    fun isPlayerSkater(go: GameObject): Boolean =
        go.getComponent<PlayerController>() != null && go.getComponent<SkateStateComponent>() != null
}
