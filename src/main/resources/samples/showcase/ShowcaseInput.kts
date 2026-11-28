// Feature Showcase (INP-11): counts presses of "showcase.ping", an action the project defines in
// Assets/Data/input.actions.json (default P, gamepad Y). No code defines it: edit or rebind it in Key Bindings.
var presses = 0

onUpdate { ctx, _ ->
    // Query every frame: the first query of an action never reports a press.
    if (ctx.input.wasActionPressed("showcase.ping")) {
        presses++
        ctx.scene.find("InputLabel")?.getComponent(ScriptUiText::class)?.args = listOf(presses.toString())
    }
}
