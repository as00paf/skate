// Feature Showcase: game UI driven by gameplay events, no HUD code. The engine sends every gameplay event to
// scripts under its event name:
// - "swim.breath" {body, fraction, warning}: the breath meter shows while a swimmer is under water (Swim area) and
//   turns red when the warning starts; it hides again once the breath is full.
// - "interaction.focus" {interactor, target, promptKey}: the prompt shows "<interact key>: Pick up" / "Open" while the
//   Items player faces a pickup or the chest, and hides when nothing is in reach.
// - "trick.completed" {trickName, score, style}: the trick label shows the name of the trick the Surfaces skater
//   just landed (trickName is its string key, e.g. "trick.kickflip") for a few seconds.
// Only a gamepad rides a board: while the player's skater stands on one and no gamepad is plugged in, a label says so.
val normal = Vector4f(0.8f, 0.95f, 1f, 1f)
val warning = Vector4f(1f, 0.3f, 0.25f, 1f)
val trickSeconds = 2.5f
var trickShownFor = -1f
val skaters = listOf("[Surfaces] Skater", "[Swim] Swimmer")
/** The skater the player got on a board with; none once the player gives it back (character.take_control). */
var riding: String? = null
val mountedBefore = mutableSetOf<String>()

fun label(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun mounted(ctx: ScriptContext, skater: String) =
    ctx.scene.find(skater)?.getComponent(ScriptMountRider::class)?.mounted == true

/** A plugged in gamepad counts even while the player uses the mouse. */
fun updateGamepadLabel(ctx: ScriptContext) {
    skaters.forEach { skater ->
        if (!mounted(ctx, skater)) mountedBefore -= skater
        else if (mountedBefore.add(skater)) riding = skater
    }
    if (ctx.input.wasActionPressed("character.take_control")) riding = null
    val rides = riding?.let { mounted(ctx, it) } == true
    label(ctx, "GamepadLabel")?.visible = rides && !ctx.input.player(0).isConnected
}

onCreate { ctx ->
    label(ctx, "BreathLabel")?.visible = false
    label(ctx, "PromptLabel")?.visible = false
    label(ctx, "TrickLabel")?.visible = false

    ctx.events.on("swim.breath") { payload ->
        val event = payload as? Map<*, *> ?: return@on
        val fraction = (event["fraction"] as? Number)?.toFloat() ?: return@on
        val warn = event["warning"] == true
        label(ctx, "BreathLabel")?.apply {
            key = if (warn) "showcase.breath.warning" else "showcase.breath"
            args = listOf(Math.round(fraction * 100f).toString())
            color = if (warn) warning else normal
            visible = fraction < 1f
        }
    }

    ctx.events.on("interaction.focus") { payload ->
        val event = payload as? Map<*, *> ?: return@on
        val promptKey = event["promptKey"] as? String
        label(ctx, "PromptLabel")?.apply {
            // Each prompt key has a showcase string that names the interact action's binding.
            if (event["target"] != null && !promptKey.isNullOrBlank()) key = "showcase.$promptKey"
            visible = event["target"] != null && !promptKey.isNullOrBlank()
        }
    }

    ctx.events.on("trick.completed") { payload ->
        val trick = (payload as? Map<*, *>)?.get("trickName") as? String ?: return@on
        label(ctx, "TrickLabel")?.apply {
            key = trick
            visible = true
        }
        trickShownFor = 0f
    }
}

onUpdate { ctx, dt ->
    updateGamepadLabel(ctx)
    if (trickShownFor < 0f) return@onUpdate
    trickShownFor += dt
    if (trickShownFor >= trickSeconds) {
        label(ctx, "TrickLabel")?.visible = false
        trickShownFor = -1f
    }
}
