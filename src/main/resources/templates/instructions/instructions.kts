// Brief "how to play" panel: InstructionsPanel shows the goal and the controls when Play starts and hides after
// SHOW_SECONDS. The instructions.toggle action (Project Settings > Input) shows or hides it at any time; once the player
// used it, the panel stays as they left it.
val TOGGLE = "instructions.toggle"
val SHOW_SECONDS = 12f

var shownFor = 0f
var toggled = false

fun panel(ctx: ScriptContext) = ctx.scene.find("InstructionsPanel")?.getComponent(ScriptUiText::class)

onCreate { ctx ->
    panel(ctx)?.visible = true
}

onUpdate { ctx, dt ->
    val p = panel(ctx) ?: return@onUpdate
    if (ctx.input.wasActionPressed(TOGGLE)) {
        toggled = true
        p.visible = !p.visible
    }
    if (!toggled && p.visible) {
        shownFor += dt
        if (shownFor >= SHOW_SECONDS) p.visible = false
    }
}
