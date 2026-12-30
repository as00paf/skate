package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.gameplay.currency.CurrencySet

internal object CurrencySetFile : GameDataFile<CurrencySet>(
    GameDataFormat(
        "game.${CurrencySet.EXTENSION}", "currency set", CurrencySet(),
        CurrencySet::decode, CurrencySet::encode, CurrencySet::validate,
    ),
)
