package com.pafoid.skate.engine.ecs.components

import kotlinx.serialization.Serializable

/** What a merchant, chest or NPC holds: currency id to amount, in the same minor units as the player's wallet. */
@Serializable
class WalletComponent(val balances: MutableMap<String, Long> = mutableMapOf()) : Component() {
    fun balance(currency: String): Long = balances[currency] ?: 0
}
