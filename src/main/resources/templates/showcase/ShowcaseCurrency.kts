// Feature Showcase: Currency station (ctx.currency, ctx.shop). The game declares "showcase.coins" in Assets/Data/game.currencies
// and a "showcase.shop" selling a hat for 5 coins (2 in stock) in Assets/Data/game.shops.
// - F3 picks up the next coin (+2 coins), F4 buys a hat from the merchant into this station's inventory.
// - Open "Currency" in the area list to see the shop (the engine's shop widget) and the HUD balance.
// Balances and the shop's stock are kept in the save slot.
val coins = listOf("[Currency] Coin 1", "[Currency] Coin 2", "[Currency] Coin 3")
var taken = 0

fun showPanel(ctx: ScriptContext, show: Boolean) {
    ctx.scene.find("[Currency] Panel canvas")?.getComponent(ScriptUiElement::class)?.visible = show
    ctx.scene.find("[Currency] HUD canvas")?.getComponent(ScriptUiElement::class)?.visible = show
}

fun say(ctx: ScriptContext, key: String) {
    ctx.scene.find("CurrencyLast")?.getComponent<ScriptUiText>()?.key = key
}

fun refresh(ctx: ScriptContext) {
    coins.forEachIndexed { i, name ->
        ctx.scene.find(name)?.transform?.position?.y = if (i < taken) -2f else 0.5f
    }
}

onCreate { ctx ->
    ctx.shop.onPurchased { _, _, _ -> say(ctx, "showcase.currency.bought") }
    ctx.events.on("ui.clicked") { click ->
        val name = (click as? ScriptUiClick)?.entity?.name ?: return@on
        when (name) {
            "Focus_currency" -> showPanel(ctx, true)
            "CurrencyClose" -> showPanel(ctx, false)
            else -> if (name.startsWith("Focus_")) showPanel(ctx, false)
        }
    }
    refresh(ctx)
}

onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed("showcase.currency.coin") && taken < coins.size) {
        taken++
        ctx.currency.add("showcase.coins", 2)
    }
    if (ctx.input.wasActionPressed("showcase.currency.buy")) {
        if (!ctx.shop.buy("showcase.shop", "skate.hat")) say(ctx, "showcase.currency.broke")
    }
    refresh(ctx)
}
