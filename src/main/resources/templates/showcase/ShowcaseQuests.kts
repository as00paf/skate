// Feature Showcase: Quests station (ctx.quests). The game declares two quests in Assets/Data/game.quests:
// "Orb hunt" (collect 3 orbs, then deliver them; objectives in order) and "Finale" (requires the orb hunt, starts by itself).
// - F6 starts the orb hunt, F7 collects the next orb (report), F8 delivers the orbs (complete), then celebrates the finale.
// - Open "Quests" in the area list to see the journal and the HUD tracker (the engine's quest widgets).
// State and progress are kept in the save slot, so a quest finished in an earlier Play stays finished.
val orbs = listOf("[Quests] Orb 1", "[Quests] Orb 2", "[Quests] Orb 3")
val gold = Vector4f(1f, 0.82f, 0.2f, 1f)
val grey = Vector4f(0.5f, 0.5f, 0.55f, 1f)

fun refresh(ctx: ScriptContext) {
    val collected = ctx.quests.progress("showcase.orbs", "collect")
    orbs.forEachIndexed { i, name ->
        ctx.scene.find(name)?.transform?.position?.y = if (i < collected) -2f else 0.7f
    }
    val delivered = ctx.quests.state("showcase.orbs") == "completed"
    ctx.scene.find("[Quests] Delivery pad")?.getComponent<ScriptMaterial>()?.color = if (delivered) gold else grey
    val celebrated = ctx.quests.state("showcase.finale") == "completed"
    ctx.scene.find("[Quests] Finale pad")?.getComponent<ScriptMaterial>()?.color = if (celebrated) gold else grey
}

fun showPanel(ctx: ScriptContext, show: Boolean) {
    ctx.scene.find("[Quests] Panel canvas")?.getComponent(ScriptUiElement::class)?.visible = show
    ctx.scene.find("[Quests] Tracker canvas")?.getComponent(ScriptUiElement::class)?.visible = show
}

onCreate { ctx ->
    ctx.quests.onCompleted { id ->
        ctx.scene.find("QuestsLast")?.getComponent<ScriptUiText>()?.apply {
            key = "showcase.quests.last"
            args = listOf("@showcase.quests." + id.removePrefix("showcase.") + ".title")
        }
        refresh(ctx)
    }
    ctx.events.on("ui.clicked") { click ->
        val name = (click as? ScriptUiClick)?.entity?.name ?: return@on
        when (name) {
            "Focus_quests" -> showPanel(ctx, true)
            "QuestsClose" -> showPanel(ctx, false)
            else -> if (name.startsWith("Focus_")) showPanel(ctx, false)
        }
    }
    refresh(ctx)
}

onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed("showcase.quests.start")) {
        ctx.quests.start("showcase.orbs")
    }
    if (ctx.input.wasActionPressed("showcase.quests.report")) {
        ctx.quests.report("showcase.orbs", "collect")
    }
    if (ctx.input.wasActionPressed("showcase.quests.finish")) {
        if (ctx.quests.state("showcase.orbs") == "completed") {
            ctx.quests.complete("showcase.finale", "celebrate")
        } else {
            ctx.quests.complete("showcase.orbs", "deliver")
        }
    }
    refresh(ctx)
}
