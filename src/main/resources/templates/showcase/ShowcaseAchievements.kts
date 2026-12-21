// Feature Showcase: Achievements station (ctx.achievements). The game declares two achievements in
// Assets/Data/game.achievements: "Collect 3 stars" (a counter, goal 3) and "Open the trophy case" (a one-shot).
// - G collects the next star (ctx.achievements.report), H opens the trophy case (ctx.achievements.unlock).
// - Open "Achievements" in the area list to see the list; it reads progress and isUnlocked.
// Progress is kept in the save slot, so stars already collected stay gone on the next Play.
val stars = listOf("[Achievements] Star 1", "[Achievements] Star 2", "[Achievements] Star 3")
val gold = Vector4f(1f, 0.82f, 0.2f, 1f)
val rows = listOf("AchievementsRow1", "AchievementsRow2")
val ids = listOf("showcase.stars", "showcase.trophy")
val titleKeys = listOf("showcase.achievements.stars.title", "showcase.achievements.trophy.title")

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent<ScriptUiText>()

fun refresh(ctx: ScriptContext) {
    val collected = ctx.achievements.progress("showcase.stars")
    stars.forEachIndexed { i, name ->
        val star = ctx.scene.find(name) ?: return@forEachIndexed
        val p = star.transform.position
        p.y = if (i < collected) -2f else 0.7f
    }
    if (ctx.achievements.isUnlocked("showcase.trophy")) {
        ctx.scene.find("[Achievements] Trophy case")?.getComponent<ScriptMaterial>()?.color = gold
    }
    rows.forEachIndexed { i, row ->
        val unlocked = ctx.achievements.isUnlocked(ids[i])
        val goal = if (i == 0) 3 else 1
        text(ctx, row)?.apply {
            key = if (unlocked) "showcase.achievements.row.unlocked" else "showcase.achievements.row.locked"
            args = listOf("@" + titleKeys[i], ctx.achievements.progress(ids[i]).toString(), goal.toString())
            color = if (unlocked) gold else Vector4f(0.85f, 0.9f, 1f, 1f)
        }
    }
}

fun showPanel(ctx: ScriptContext, show: Boolean) {
    ctx.scene.find("[Achievements] Panel canvas")?.getComponent(ScriptUiElement::class)?.visible = show
}

onCreate { ctx ->
    ctx.achievements.onUnlocked { id ->
        val index = ids.indexOf(id)
        if (index >= 0) {
            text(ctx, "AchievementsLast")?.apply {
                key = "showcase.achievements.last"
                args = listOf("@" + titleKeys[index])
            }
        }
        refresh(ctx)
    }
    ctx.events.on("ui.clicked") { click ->
        val name = (click as? ScriptUiClick)?.entity?.name ?: return@on
        when (name) {
            "Focus_achievements" -> showPanel(ctx, true)
            "AchievementsClose" -> showPanel(ctx, false)
            else -> if (name.startsWith("Focus_")) showPanel(ctx, false)
        }
    }
    refresh(ctx)
}

onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed("showcase.achievements.star")) {
        ctx.achievements.report("showcase.stars")
        refresh(ctx)
    }
    if (ctx.input.wasActionPressed("showcase.achievements.trophy")) {
        ctx.achievements.unlock("showcase.trophy")
        refresh(ctx)
    }
}
