package com.pafoid.skate.engine.gameplay.items

import com.pafoid.skate.engine.assets.serialization.Vector3fSerializer
import com.pafoid.skate.engine.gameplay.appearance.MaterialOverride
import com.pafoid.skate.engine.physics3d.cloth.ClothProfile
import kotlinx.serialization.Serializable
import org.joml.Vector3f

/** Categories are free-form [tags] rather than an engine enum, so a game can add its own. */
@Serializable
data class ItemDef(
    /** E.g. `cap.red`. */
    val id: String,
    /** A string-table key, not literal text. */
    val nameKey: String = "",
    val iconPath: String? = null,
    /** 1 = not stackable. */
    val maxStack: Int = 1,
    /** Null = never wears out. */
    val maxDurability: Int? = null,
    val tags: Set<String> = emptySet(),
    /** Null = cannot be equipped. */
    val equip: EquipDef? = null,
    /** E.g. `resist.fire` = 0.3. */
    val stats: Map<String, Float> = emptyMap(),
) {
    val stackLimit: Int get() = maxStack.coerceAtLeast(1)
}

/**
 * A rigid item sits on the slot's socket, adjusted by [offset] (metres), [rotationDeg] and [scale], so one socket fits
 * a cap and a helmet alike. A [skinned] item is skinned by the wearer's skeleton, joints remapped by bone name; with
 * a [cloth] profile the part below its cut is simulated and moves with speed and wind.
 */
@Serializable
data class EquipDef(
    val slot: String,
    /** Empty = nothing to draw. */
    val model: String = "",
    val skinned: Boolean = false,
    val hidesParts: List<String> = emptyList(),
    val offset: @Serializable(with = Vector3fSerializer::class) Vector3f = Vector3f(),
    val rotationDeg: @Serializable(with = Vector3fSerializer::class) Vector3f = Vector3f(),
    val scale: @Serializable(with = Vector3fSerializer::class) Vector3f = Vector3f(1f, 1f, 1f),
    val materialOverrides: Map<String, MaterialOverride> = emptyMap(),
    /** Only used when [skinned]. Null = the item only follows the bones. */
    val cloth: ClothProfile? = null,
)

/** [durability] is null for items that never wear out. */
@Serializable
data class ItemStack(val itemId: String, var count: Int, var durability: Int? = null)
