// The Skate game's on-screen texts, driven by gameplay events:
// - "interaction.focus" {target, promptKey}: what the interact button does, while the skater stands at a pickup;
// - "inventory.added" {itemId}: what was picked up and how to wear it;
// - "trick.completed" {trickName}: the name of the trick just landed (a string key such as "trick.kickflip").
val TRICK_SECONDS = 2.5f
val MESSAGE_SECONDS = 6f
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
    ctx.events.on("trick.completed") { payload ->
        ((payload as? Map<*, *>)?.get("trickName") as? String)?.let { show(ctx, "TrickLabel", it, TRICK_SECONDS) }
    }
}

onUpdate { ctx, dt ->
    left.keys.toList().forEach { name ->
        val seconds = left.getValue(name) - dt
        if (seconds <= 0f) hide(ctx, name) else left[name] = seconds
    }
}
