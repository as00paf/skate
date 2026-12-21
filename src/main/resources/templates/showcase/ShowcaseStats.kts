// Feature Showcase: Stats station (ctx.stats). The station holds speed (4), strength (1) and the derived damage
// (twice the strength) in its Stats component.
// - Z: +50% speed for 5 s (a timed percentAdd modifier; pressing again refreshes it).
// - X: +1 strength, stacking up to 3 (a modifier with a stack key).
// - V: removes both buffs (removeBySource).
// - Open "Stats" in the area list to see the live readout; the pads sink while their buff is active.
val rows = listOf("StatsSpeedRow", "StatsStrengthRow", "StatsDamageRow")
val stats = listOf("speed", "strength", "damage")
val gold = Vector4f(1f, 0.82f, 0.2f, 1f)
val normal = Vector4f(0.85f, 0.9f, 1f, 1f)
val padUp = 0.15f

fun shown(v: Float) = (Math.round(v * 10f) / 10f).toString()

fun setPad(ctx: ScriptContext, name: String, y: Float) {
    ctx.scene.find(name)?.transform?.position?.y = y
}

fun refresh(ctx: ScriptContext) {
    rows.forEachIndexed { i, row ->
        val stat = stats[i]
        val value = ctx.stats.get(stat)
        ctx.scene.find(row)?.getComponent<ScriptUiText>()?.apply {
            args = listOf(shown(value), shown(ctx.stats.base(stat)))
            color = if (value > ctx.stats.base(stat)) gold else normal
        }
    }
    val boosted = ctx.stats.get("speed") > ctx.stats.base("speed")
    setPad(ctx, "[Stats] Speed pad", if (boosted) 0.05f else padUp)
    val stacks = ctx.stats.get("strength") - ctx.stats.base("strength")
    setPad(ctx, "[Stats] Strength pad", padUp - 0.03f * stacks)
}

fun showPanel(ctx: ScriptContext, show: Boolean) {
    ctx.scene.find("[Stats] Panel canvas")?.getComponent(ScriptUiElement::class)?.visible = show
}

onCreate { ctx ->
    ctx.stats.onChanged { _, _, _ -> refresh(ctx) }
    ctx.events.on("ui.clicked") { click ->
        val name = (click as? ScriptUiClick)?.entity?.name ?: return@on
        when (name) {
            "Focus_stats" -> showPanel(ctx, true)
            "StatsClose" -> showPanel(ctx, false)
            else -> if (name.startsWith("Focus_")) showPanel(ctx, false)
        }
    }
    refresh(ctx)
}

onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed("showcase.stats.speed")) {
        ctx.stats.addModifier("speed", "percentAdd", 0.5f, "showcase.stats.speed", 5f)
    }
    if (ctx.input.wasActionPressed("showcase.stats.strength")) {
        ctx.stats.addModifier(ScriptStatModifier("strength", "add", 1f, 0f, "showcase.stats.strength", 3))
    }
    if (ctx.input.wasActionPressed("showcase.stats.clear")) {
        ctx.stats.removeBySource("showcase.stats.speed")
        ctx.stats.removeBySource("showcase.stats.strength")
    }
    refresh(ctx)
}
