// Start menu: Play opens the open scene "Game", Quit closes the game, and the touch controls button turns the game's
// on-screen buttons on or off (kept in the save slot "falling-blocks" with the best score, which BestText shows).
// Deco_0 .. Deco_27 are the blocks of seven pieces that drift down behind the menu.

import org.joml.Vector3f
import org.joml.Vector4f

val SLOT = "falling-blocks"
val BEST_KEY = "blocks.best"
val TOUCH_KEY = "blocks.touch"
val PIECES = 7

val SHAPES = listOf(
    listOf(-1 to 0, 0 to 0, 1 to 0, 2 to 0),
    listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1),
    listOf(-1 to 0, 0 to 0, 1 to 0, 0 to 1),
    listOf(0 to 0, 1 to 0, -1 to 1, 0 to 1),
    listOf(-1 to 0, 0 to 0, 0 to 1, 1 to 1),
    listOf(-1 to 0, 0 to 0, 1 to 0, -1 to 1),
    listOf(-1 to 0, 0 to 0, 1 to 0, 1 to 1),
)
val COLORS = listOf(
    Vector4f(0.10f, 0.90f, 1.00f, 1f),
    Vector4f(1.00f, 0.88f, 0.10f, 1f),
    Vector4f(0.72f, 0.25f, 1.00f, 1f),
    Vector4f(0.25f, 0.95f, 0.30f, 1f),
    Vector4f(1.00f, 0.22f, 0.30f, 1f),
    Vector4f(0.20f, 0.45f, 1.00f, 1f),
    Vector4f(1.00f, 0.55f, 0.10f, 1f),
)

class Piece(var x: Float, var y: Float, val z: Float, val speed: Float, var angle: Float, val spin: Float)

var blocks: List<ScriptEntity> = emptyList()
val pieces = mutableListOf<Piece>()
var touchOn = false
var starting = false

fun savedBest(ctx: ScriptContext): Int {
    val data = ctx.saves.data
    if (data[BEST_KEY] == null && ctx.saves.exists(SLOT)) ctx.saves.load(SLOT)
    return data[BEST_KEY] as? Int ?: 0
}

fun showTouchChoice(ctx: ScriptContext) {
    ctx.scene.find("TouchButton")?.getComponent(ScriptUiButton::class)?.labelArgs =
        listOf(if (touchOn) "@blocks.on" else "@blocks.off")
    ctx.scene.find("TouchHelp")?.getComponent(ScriptUiElement::class)?.visible = touchOn
    ctx.scene.find("Instructions")?.getComponent(ScriptUiElement::class)?.visible = !touchOn
}

fun sfx(ctx: ScriptContext) {
    ctx.scene.find("SfxSelect")?.getComponent(ScriptAudioSource::class)?.play()
}

/** Pieces fall on the right of the screen, further back the higher [i], so the menu column stays readable. */
fun newPiece(ctx: ScriptContext, i: Int, top: Boolean): Piece {
    val z = -3f - (i % 3) * 2.5f
    val y = if (top) 11f + ctx.random.range(0f, 4f) else ctx.random.range(-8f, 9f)
    return Piece(ctx.random.range(2f, 14f), y, z, ctx.random.range(0.8f, 1.8f), ctx.random.range(0f, 360f),
        ctx.random.range(-25f, 25f))
}

fun drawPieces() {
    pieces.forEachIndexed { p, piece ->
        val rad = Math.toRadians(piece.angle.toDouble())
        val cos = Math.cos(rad).toFloat()
        val sin = Math.sin(rad).toFloat()
        val dim = 0.55f - (p % 3) * 0.12f
        SHAPES[p].forEachIndexed { k, (cx, cy) ->
            val block = blocks.getOrNull(p * 4 + k) ?: return@forEachIndexed
            block.transform.position.set(piece.x + cx * cos + cy * sin, piece.y + cx * sin - cy * cos, piece.z)
            block.transform.rotation.z = piece.angle
            block.getComponent(ScriptMaterial::class)?.let {
                val c = COLORS[p]
                it.color = Vector4f(c.x * dim, c.y * dim, c.z * dim, 1f)
                it.emissive = Vector3f(c.x, c.y, c.z).mul(0.35f * dim)
            }
        }
    }
}

onCreate { ctx ->
    blocks = (0 until PIECES * 4).mapNotNull { ctx.scene.find("Deco_$it") }
    repeat(PIECES) { pieces += newPiece(ctx, it, top = false) }
    val best = savedBest(ctx)
    touchOn = ctx.saves.data[TOUCH_KEY] == true
    ctx.scene.find("BestText")?.getComponent(ScriptUiText::class)?.args = listOf("$best")
    showTouchChoice(ctx)
    ctx.events.on("ui.clicked") { payload ->
        when ((payload as? ScriptUiClick)?.entity?.name) {
            "PlayButton" -> if (!starting) {
                starting = true
                sfx(ctx)
                ctx.scene.load("Game")
            }
            "TouchButton" -> {
                touchOn = !touchOn
                ctx.saves.data[TOUCH_KEY] = touchOn
                ctx.saves.save(SLOT)
                sfx(ctx)
                showTouchChoice(ctx)
            }
            "QuitButton" -> ctx.game.quit()
        }
    }
    drawPieces()
}

onUpdate { ctx, dt ->
    pieces.forEachIndexed { i, piece ->
        piece.y -= piece.speed * dt
        piece.angle += piece.spin * dt
        if (piece.y < -12f) pieces[i] = newPiece(ctx, i, top = true)
    }
    drawPieces()
}
