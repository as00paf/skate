// Feature Showcase (INP-11): counts presses of "showcase.ping", an action the project defines in
// Assets/Data/input.actions.json (default P, gamepad Y). No code defines it: edit or rebind it in Key Bindings.
// SCR-08: the two lines below are script parameters. Select [UI] InputController to edit them in the inspector.
// @param step: Int = 1
// @param start: Int = 0
var presses = 0
var step = 1

fun show(ctx: ScriptContext) {
    ctx.scene.find("InputLabel")?.getComponent(ScriptUiText::class)?.args = listOf(presses.toString())
}

onCreate { ctx ->
    presses = ctx.properties["start"]?.toIntOrNull() ?: 0
    step = ctx.properties["step"]?.toIntOrNull() ?: 1
    show(ctx)
}

onUpdate { ctx, _ ->
    // Query every frame: the first query of an action never reports a press.
    if (ctx.input.wasActionPressed("showcase.ping")) {
        presses += step
        show(ctx)
    }
}
