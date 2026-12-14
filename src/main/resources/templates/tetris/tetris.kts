// Tetris game logic as a Skate Kotlin script. Attach to one entity.
// The scene must contain the pooled cube entities Cell_0 .. Cell_203 (10x20 board + 4 for the falling piece).
// Optional entities: Ghost_0..3 (landing preview), Next_0..3 (next piece), Shade (dims the board on game over),
// texts ScoreText, LinesText, LevelText, BestText, PausedText, GameOverText, FinalScoreText, RestartText,
// and sounds SfxMove, SfxRotate, SfxLock, SfxClear, SfxTetris, SfxOver.
// Game over shows the final score for GAME_OVER_SECONDS, then switches to the open scene "GameOver" (if it is open).
// Controls are the project's input actions (Project Settings > Input): tetris.left / tetris.right move (hold to
// repeat), tetris.rotate, tetris.rotate_back, tetris.soft_drop, tetris.hard_drop, tetris.pause, tetris.restart.

import java.util.Random
import org.joml.Vector3f
import org.joml.Vector4f

val COLS = 10
val ROWS = 20
val POOL = COLS * ROWS + 4
val HIDDEN_Y = -1000f
val LEFT = "tetris.left"
val RIGHT = "tetris.right"
val SOFT_DROP = "tetris.soft_drop"
val HARD_DROP = "tetris.hard_drop"
val ROTATE = "tetris.rotate"
val ROTATE_BACK = "tetris.rotate_back"
val PAUSE = "tetris.pause"
val RESTART = "tetris.restart"

// Hold a direction: one step at once, then repeats after DAS seconds every ARR seconds
val DAS = 0.16f
val ARR = 0.05f
val SOFT_DROP_INTERVAL = 0.03f
// A piece on the ground locks after this long; moving or rotating it restarts the wait, up to MAX_LOCK_RESETS times
val LOCK_DELAY = 0.5f
val MAX_LOCK_RESETS = 15
val GAME_OVER_SECONDS = 3f

// Cells relative to the piece pivot, y grows downwards on the board
val SHAPES = listOf(
    listOf(-1 to 0, 0 to 0, 1 to 0, 2 to 0), // I
    listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1),  // O (does not rotate)
    listOf(-1 to 0, 0 to 0, 1 to 0, 0 to 1), // T
    listOf(0 to 0, 1 to 0, -1 to 1, 0 to 1), // S
    listOf(-1 to 0, 0 to 0, 0 to 1, 1 to 1), // Z
    listOf(-1 to 0, 0 to 0, 1 to 0, -1 to 1), // J
    listOf(-1 to 0, 0 to 0, 1 to 0, 1 to 1), // L
)
// Where a blocked rotation tries next: in place, one step aside, up one, two steps aside (simple wall and floor kicks)
val KICKS = listOf(0 to 0, -1 to 0, 1 to 0, 0 to -1, -2 to 0, 2 to 0)
val LINE_SCORES = intArrayOf(0, 100, 300, 500, 800)

val COLORS = listOf(
    Vector4f(0.10f, 0.90f, 1.00f, 1f), // I cyan
    Vector4f(1.00f, 0.88f, 0.10f, 1f), // O yellow
    Vector4f(0.72f, 0.25f, 1.00f, 1f), // T purple
    Vector4f(0.25f, 0.95f, 0.30f, 1f), // S green
    Vector4f(1.00f, 0.22f, 0.30f, 1f), // Z red
    Vector4f(0.20f, 0.45f, 1.00f, 1f), // J blue
    Vector4f(1.00f, 0.55f, 0.10f, 1f), // L orange
)
val GLOW = 0.35f
val GHOST = 0.4f

// 0 = empty, otherwise shape index + 1 (the color of the locked cell)
var board = Array(ROWS) { IntArray(COLS) }
var rng = Random(1)
val bag = mutableListOf<Int>()
var cells: List<Pair<Int, Int>> = emptyList()
var shape = 0
var next = 0
var px = 0
var py = 0
var fallTimer = 0f
var lockTimer = 0f
var lockResets = 0
var moveDir = 0
var dasTimer = 0f
var score = 0
var lines = 0
var best = 0
var gameOver = false
var gameOverTimer = 0f
var switched = false
var paused = false
lateinit var pool: List<ScriptEntity>
var ghosts: List<ScriptEntity> = emptyList()
var nexts: List<ScriptEntity> = emptyList()

fun level() = lines / 10 + 1
fun fallInterval() = maxOf(0.05f, 0.8f * Math.pow(0.85, (level() - 1).toDouble()).toFloat())

fun fits(c: List<Pair<Int, Int>>, x: Int, y: Int) = c.all { (cx, cy) ->
    val bx = x + cx
    val by = y + cy
    bx in 0 until COLS && by < ROWS && (by < 0 || board[by][bx] == 0)
}

fun onGround() = !fits(cells, px, py + 1)

/** 7-bag: every piece once, in a shuffled order, then a new bag. */
fun draw(): Int {
    if (bag.isEmpty()) bag.addAll((0 until SHAPES.size).shuffled(rng))
    return bag.removeAt(0)
}

fun sfx(ctx: ScriptContext, name: String) {
    ctx.scene.find(name)?.getComponent(ScriptAudioSource::class)?.play()
}

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun hud(ctx: ScriptContext) {
    text(ctx, "ScoreText")?.args = listOf("$score")
    text(ctx, "LinesText")?.args = listOf("$lines")
    text(ctx, "LevelText")?.args = listOf("${level()}")
    text(ctx, "BestText")?.args = listOf("$best")
    text(ctx, "PausedText")?.visible = paused && !gameOver
    listOf("GameOverText", "FinalScoreText", "RestartText").forEach { text(ctx, it)?.visible = gameOver }
    text(ctx, "FinalScoreText")?.args = listOf("$score", "$lines")
    ctx.scene.find("Shade")?.transform?.position?.y = if (gameOver || paused) (ROWS - 1) / 2f else HIDDEN_Y
}

/** After a successful move or rotation on the ground the lock wait restarts (a limited number of times). */
fun moved() {
    if (onGround() && lockResets < MAX_LOCK_RESETS) { lockTimer = 0f; lockResets++ }
}

fun spawn(ctx: ScriptContext) {
    shape = next
    next = draw()
    cells = SHAPES[shape]
    px = COLS / 2 - 1
    py = 0
    fallTimer = 0f
    lockTimer = 0f
    lockResets = 0
    if (!fits(cells, px, py)) {
        gameOver = true
        gameOverTimer = 0f
        best = maxOf(best, score)
        ctx.log.info("gameover score=$score lines=$lines")
        ctx.events.emit("tetris.gameover", score)
        sfx(ctx, "SfxOver")
        hud(ctx)
    }
}

fun reset(ctx: ScriptContext) {
    board = Array(ROWS) { IntArray(COLS) }
    bag.clear()
    score = 0
    lines = 0
    gameOver = false
    switched = false
    paused = false
    moveDir = 0
    next = draw()
    ctx.log.info("start score=0")
    spawn(ctx)
    hud(ctx)
}

fun lock(ctx: ScriptContext) {
    cells.forEach { (cx, cy) -> board.getOrNull(py + cy)?.set(px + cx, shape + 1) }
    val kept = board.filter { row -> row.any { it == 0 } }
    val cleared = ROWS - kept.size
    if (cleared > 0) {
        board = (List(cleared) { IntArray(COLS) } + kept).toTypedArray()
        lines += cleared
        score += LINE_SCORES[cleared] * level()
        ctx.log.info("score=$score lines=$lines level=${level()}")
        ctx.events.emit("tetris.score", score)
        sfx(ctx, if (cleared == 4) "SfxTetris" else "SfxClear")
    } else {
        sfx(ctx, "SfxLock")
    }
    spawn(ctx)
    hud(ctx)
}

fun shift(ctx: ScriptContext, dx: Int) {
    if (fits(cells, px + dx, py)) { px += dx; moved(); sfx(ctx, "SfxMove") }
}

fun rotate(ctx: ScriptContext, clockwise: Boolean) {
    if (shape == 1) return
    val turned = cells.map { (x, y) -> if (clockwise) -y to x else y to -x }
    val kick = KICKS.firstOrNull { (dx, dy) -> fits(turned, px + dx, py + dy) } ?: return
    cells = turned
    px += kick.first
    py += kick.second
    moved()
    sfx(ctx, "SfxRotate")
}

fun hardDrop(ctx: ScriptContext) {
    var dropped = 0
    while (fits(cells, px, py + 1)) { py++; dropped++ }
    score += dropped * 2
    lock(ctx)
}

/** Left/Right: a press moves at once; held, it repeats after DAS every ARR. */
fun horizontal(ctx: ScriptContext, dt: Float) {
    val input = ctx.input
    val pressed = when {
        input.wasActionPressed(LEFT) -> -1
        input.wasActionPressed(RIGHT) -> 1
        else -> 0
    }
    val held = when {
        moveDir != 0 && input.isActionDown(if (moveDir < 0) LEFT else RIGHT) -> moveDir
        input.isActionDown(LEFT) -> -1
        input.isActionDown(RIGHT) -> 1
        else -> 0
    }
    if (pressed != 0) {
        moveDir = pressed
        dasTimer = DAS
        shift(ctx, pressed)
        return
    }
    if (held != moveDir) { moveDir = held; dasTimer = DAS }
    if (moveDir == 0) return
    dasTimer -= dt
    while (dasTimer <= 0f) {
        shift(ctx, moveDir)
        dasTimer += ARR
    }
}

fun gravity(ctx: ScriptContext, dt: Float) {
    val soft = ctx.input.isActionDown(SOFT_DROP)
    if (onGround()) {
        lockTimer += dt
        if (lockTimer >= LOCK_DELAY) lock(ctx)
        return
    }
    fallTimer += dt
    val interval = if (soft) minOf(SOFT_DROP_INTERVAL, fallInterval()) else fallInterval()
    while (!gameOver && fallTimer >= interval && !onGround()) {
        fallTimer -= interval
        py++
        if (soft) score++
    }
    if (onGround()) fallTimer = 0f
    if (soft) hud(ctx)
}

fun place(cell: ScriptEntity, x: Float, y: Float, color: Vector4f, glow: Float) {
    cell.transform.position.set(x, y, 0f)
    cell.getComponent(ScriptMaterial::class)?.let {
        it.color = color
        it.emissive = Vector3f(color.x, color.y, color.z).mul(glow)
    }
}

fun hide(cell: ScriptEntity) = cell.transform.position.set(0f, HIDDEN_Y, 0f)

fun boardX(col: Int) = col - (COLS - 1) / 2f
fun boardY(row: Int) = (ROWS - 1 - row).toFloat()

fun render() {
    var i = 0
    for (r in 0 until ROWS) for (c in 0 until COLS) if (board[r][c] != 0) place(pool[i++], boardX(c), boardY(r), COLORS[board[r][c] - 1], GLOW)
    if (!gameOver) cells.forEach { (cx, cy) -> place(pool[i++], boardX(px + cx), boardY(py + cy), COLORS[shape], GLOW * 1.6f) }
    while (i < POOL) hide(pool[i++])
    // Ghost: where a hard drop would land
    var gy = py
    while (!gameOver && fits(cells, px, gy + 1)) gy++
    ghosts.forEachIndexed { k, g ->
        val (cx, cy) = cells.getOrNull(k) ?: (0 to 0)
        if (gameOver || gy == py) hide(g)
        else place(g, boardX(px + cx), boardY(gy + cy), Vector4f(COLORS[shape]).mul(GHOST, GHOST, GHOST, 1f), GHOST)
    }
    nexts.forEachIndexed { k, n ->
        val (cx, cy) = SHAPES[next][k]
        if (gameOver) hide(n)
        else n.transform.position.set(9f + cx, 14f - cy, 0f).also {
            n.getComponent(ScriptMaterial::class)?.let { m ->
                m.color = COLORS[next]
                m.emissive = Vector3f(COLORS[next].x, COLORS[next].y, COLORS[next].z).mul(GLOW)
            }
        }
    }
}

onCreate { ctx ->
    rng = Random(ctx.properties["seed"]?.toLongOrNull() ?: System.nanoTime())
    pool = (0 until POOL).map { ctx.scene.find("Cell_$it") ?: error("Missing Cell_$it") }
    ghosts = (0 until 4).mapNotNull { ctx.scene.find("Ghost_$it") }
    nexts = (0 until 4).mapNotNull { ctx.scene.find("Next_$it") }
    reset(ctx)
    render()
}

onUpdate { ctx, dt ->
    val input = ctx.input
    if (input.wasActionPressed(RESTART)) reset(ctx)
    if (gameOver) {
        gameOverTimer += dt
        if (!switched && gameOverTimer >= GAME_OVER_SECONDS) {
            switched = true
            ctx.scene.load("GameOver")
        }
    } else {
        if (input.wasActionPressed(PAUSE)) { paused = !paused; hud(ctx) }
        if (!paused) {
            horizontal(ctx, dt)
            if (input.wasActionPressed(ROTATE)) rotate(ctx, clockwise = true)
            if (input.wasActionPressed(ROTATE_BACK)) rotate(ctx, clockwise = false)
            if (input.wasActionPressed(HARD_DROP)) hardDrop(ctx) else gravity(ctx, dt)
        }
    }
    render()
}
