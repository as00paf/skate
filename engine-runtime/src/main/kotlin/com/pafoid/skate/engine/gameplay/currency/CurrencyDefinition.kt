package com.pafoid.skate.engine.gameplay.currency

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Balances are [Long] in minor units; [decimals] only tells the UI where to put the point. */
@Serializable
data class CurrencyDefinition(
    val id: String,
    val nameKey: String,
    val symbolKey: String = "",
    val icon: String = "",
    val initial: Long = 0,
    val min: Long = 0,
    val max: Long = Long.MAX_VALUE,
    /** A non-persistent currency goes back to [initial] when a save is loaded. */
    val persistent: Boolean = true,
    val decimals: Int = 0,
)

/** The `.currencies` asset: one per game. */
@Serializable
data class CurrencySet(val currencies: List<CurrencyDefinition> = emptyList()) {
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        val seen = HashSet<String>()
        for (currency in currencies) {
            if (currency.id.isBlank()) {
                problems += "A currency has a blank id"
            } else if (!seen.add(currency.id)) {
                problems += "Currency '${currency.id}' is defined twice"
            }
            if (currency.min > currency.max || currency.initial !in currency.min..currency.max) {
                problems += "Currency '${currency.id}' needs min <= initial <= max"
            }
            if (currency.decimals < 0) problems += "Currency '${currency.id}' has negative decimals"
        }
        return problems
    }

    fun encode(): String = JSON.encodeToString(serializer(), this)

    companion object {
        const val EXTENSION = "currencies"

        private val JSON = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

        fun decode(text: String): CurrencySet = JSON.decodeFromString(serializer(), text)
    }
}

/** What something costs: currency id to amount. */
typealias Cost = Map<String, Long>
