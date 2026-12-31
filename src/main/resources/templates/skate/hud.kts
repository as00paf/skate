// The Skate game's on-screen texts, driven by gameplay events:
// - "interaction.focus" {target, promptKey}: what the interact button does, while the skater stands at a pickup;
// - "inventory.added" {itemId}: what was picked up and how to wear it;
// - "trick.completed" {trickName}: the name of the trick just landed (a string key such as "trick.kickflip");
// - "mount.recalled": the board is in the skater's hand.
// It also reads the action toggle_mount: pressed out of the board's reach, the message says how to call the board.
// Only a gamepad rides: a skater on the board with none plugged in gets a message that says so.
val TRICK_SECONDS = 2.5f
val MESSAGE_SECONDS = 6f
/** How near the board the skater can get on: the Range of the skater's Mount Rider component (m). */
val BOARD_RANGE = 1.5f
val BOARD_FAR = "skate.board.far"
val PICKED = mapOf("skate.hat" to "skate.picked.hat", "skate.glasses" to "skate.picked.glasses")

val left = mutableMapOf<String, Float>()

fun label(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun show(ctx: ScriptContext, name: String, textKey: String, seconds: Float) {
    label(ctx, name)?.apply {
        key = textKey
        visible = true
    }
    left[name] = seconds
}

fun hide(ctx: ScriptContext, name: String) {
    label(ctx, name)?.visible = false
    left.remove(name)
}

/** False without a board in the scene. */
fun boardOutOfReach(ctx: ScriptContext): Boolean {
    val skater = ctx.scene.find("Skater") ?: return false
    val board = ctx.scene.find("Skateboard") ?: return false
    return skater.transform.position.distance(board.transform.position) > BOARD_RANGE
}

/** A plugged in gamepad counts even while the player uses the mouse. */
fun needsGamepad(ctx: ScriptContext): Boolean =
    ctx.scene.find("Skater")?.getComponent(ScriptMountRider::class)?.mounted == true &&
        !ctx.input.player(0).isConnected

onCreate { ctx ->
    listOf("PromptLabel", "MessageLabel", "TrickLabel").forEach { hide(ctx, it) }

    ctx.events.on("interaction.focus") { payload ->
        val promptKey = (payload as? Map<*, *>)?.get("promptKey") as? String
        label(ctx, "PromptLabel")?.apply {
            if (!promptKey.isNullOrBlank()) key = promptKey
            visible = !promptKey.isNullOrBlank()
        }
    }
    ctx.events.on("inventory.added") { payload ->
        PICKED[(payload as? Map<*, *>)?.get("itemId")]?.let { show(ctx, "MessageLabel", it, MESSAGE_SECONDS) }
    }
    ctx.events.on("inventory.equipped") { hide(ctx, "MessageLabel") }
    ctx.events.on("mount.recalled") {
        if (label(ctx, "MessageLabel")?.key == BOARD_FAR) hide(ctx, "MessageLabel")
    }
    ctx.events.on("trick.completed") { payload ->
        ((payload as? Map<*, *>)?.get("trickName") as? String)?.let { show(ctx, "TrickLabel", it, TRICK_SECONDS) }
    }
}

onUpdate { ctx, dt ->
    // On a gamepad one button does both, so a press out of reach calls the board already.
    val asksForBoard = ctx.input.wasActionPressed("toggle_mount") && !ctx.input.wasActionPressed("mount.recall")
    if (asksForBoard && boardOutOfReach(ctx)) show(ctx, "MessageLabel", BOARD_FAR, MESSAGE_SECONDS)

    label(ctx, "GamepadLabel")?.visible = needsGamepad(ctx)

    left.keys.toList().forEach { name ->
        val seconds = left.getValue(name) - dt
        if (seconds <= 0f) hide(ctx, name) else left[name] = seconds
    }
}
