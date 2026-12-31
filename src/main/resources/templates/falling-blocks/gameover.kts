// Game over screen: shows the result the game left in ctx.saves.data["blocks.last"] (score, lines, level, 1 for a new
// best) and the saved best score. Play again (or the blocks.restart action) returns to the open scene "Game", which
// restarts the game script; Main menu opens the scene "Menu".

import org.joml.Vector4f

val RESTART = "blocks.restart"
val SLOT = "falling-blocks"
val BEST_KEY = "blocks.best"
val LAST_KEY = "blocks.last"
val TOUCH_KEY = "blocks.touch"

var newBest = false
var time = 0f
var leaving = false

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun savedBest(ctx: ScriptContext): Int {
    val data = ctx.saves.data
    if (data[BEST_KEY] == null && ctx.saves.exists(SLOT)) ctx.saves.load(SLOT)
    return data[BEST_KEY] as? Int ?: 0
}

fun leave(ctx: ScriptContext, scene: String) {
    if (leaving) return
    leaving = true
    ctx.scene.find("SfxSelect")?.getComponent(ScriptAudioSource::class)?.play()
    ctx.scene.load(scene)
}

onCreate { ctx ->
    val last = (ctx.saves.data[LAST_KEY] as? List<*>)?.map { it as? Int ?: 0 } ?: listOf(0, 0, 1, 0)
    val best = maxOf(savedBest(ctx), last[0])
    newBest = last[3] == 1
    text(ctx, "FinalScoreText")?.args = listOf("${last[0]}")
    text(ctx, "StatsText")?.args = listOf("${last[1]}", "${last[2]}")
    text(ctx, "BestText")?.args = listOf("$best")
    text(ctx, "NewBestText")?.visible = newBest
    val touchOn = ctx.saves.data[TOUCH_KEY] == true
    text(ctx, "Hint")?.key = if (touchOn) "blocks.gameover.hint.touch" else "blocks.gameover.hint"
    ctx.events.on("ui.clicked") { payload ->
        when ((payload as? ScriptUiClick)?.entity?.name) {
            "AgainButton" -> leave(ctx, "Game")
            "MenuButton" -> leave(ctx, "Menu")
        }
    }
}

onUpdate { ctx, dt ->
    if (ctx.input.wasActionPressed(RESTART)) leave(ctx, "Game")
    time += dt
    if (newBest) {
        val glow = 0.75f + 0.25f * Math.sin(time * 6.0).toFloat()
        text(ctx, "NewBestText")?.color = Vector4f(1f, 0.88f * glow, 0.1f, 1f)
    }
}
