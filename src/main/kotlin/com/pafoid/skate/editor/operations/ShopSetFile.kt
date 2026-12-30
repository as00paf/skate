package com.pafoid.skate.editor.operations

import com.pafoid.skate.engine.gameplay.currency.ShopSet

internal object ShopSetFile : GameDataFile<ShopSet>(
    GameDataFormat(
        "game.${ShopSet.EXTENSION}", "shop set", ShopSet(), ShopSet::decode, ShopSet::encode, ShopSet::validate,
    ),
)
