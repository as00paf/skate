// Falling Blocks game logic as a Skate Kotlin script. Attach to one entity.
// The scene must contain the pooled cube entities Cell_0 .. Cell_203 (10x20 board + 4 for the falling piece).
// Optional entities: Ghost_0..3 (landing preview), Next_0..3 (next piece), Flash_0..3 (bars over cleared rows),
// Shade (dims the board on pause and game over), Camera (shakes on hard drops), texts ScoreText, LinesText, LevelText,
// BestText, ClearText, LevelUpText, PausedText, PausedHintText, GameOverText, FinalScoreText, RestartText, the TouchPad
// canvas with its TouchLeft / TouchRight / TouchDown / TouchRotate / TouchDrop / TouchPause buttons, and sounds SfxMove,
// SfxRotate, SfxLock, SfxClear, SfxQuad, SfxLevel, SfxOver.
// The best score is kept in the save slot "falling-blocks" (ctx.saves), so it survives quitting the game. Game over shows the
// final score for GAME_OVER_SECONDS, then switches to the open scene "GameOver" (if it is open) with the result in
// ctx.saves.data["blocks.last"].
// Controls are the project's input actions (Project Settings > Input): blocks.left / blocks.right move (hold to
// repeat), blocks.rotate, blocks.rotate_back, blocks.soft_drop, blocks.hard_drop, blocks.pause, blocks.restart.
// The touch pad shows when the menu's touch controls are on (ctx.saves.data["blocks.touch"]), and the Instructions panel,
// which names keys, only when they are off.

import java.util.Random
import org.joml.Vector3f
import org.joml.Vector4f

val COLS = 10
val ROWS = 20
val POOL = COLS * ROWS + 4
val HIDDEN_Y = -1000f
val LEFT = "blocks.left"
val RIGHT = "blocks.right"
val SOFT_DROP = "blocks.soft_drop"
val HARD_DROP = "blocks.hard_drop"
val ROTATE = "blocks.rotate"
val ROTATE_BACK = "blocks.rotate_back"
val PAUSE = "blocks.pause"
val RESTART = "blocks.restart"
val SLOT = "falling-blocks"
val BEST_KEY = "blocks.best"
val TOUCH_KEY = "blocks.touch"
val LAST_KEY = "blocks.last"

// Hold a direction: one step at once, then repeats after DAS seconds every ARR seconds
val DAS = 0.16f
val ARR = 0.05f
val SOFT_DROP_INTERVAL = 0.03f
// A piece on the ground locks after this long; moving or rotating it restarts the wait, up to MAX_LOCK_RESETS times
val LOCK_DELAY = 0.5f
val MAX_LOCK_RESETS = 15
val GAME_OVER_SECONDS = 3f
val FLASH_SECONDS = 0.35f
val POPUP_SECONDS = 1.2f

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
// Popup colour per number of rows cleared at once
val CLEAR_COLORS = listOf(Vector4f(1f), Vector4f(0.10f, 0.90f, 1.00f, 1f), Vector4f(0.25f, 0.95f, 0.30f, 1f),
    Vector4f(1.00f, 0.55f, 0.10f, 1f), Vector4f(1.00f, 0.88f, 0.10f, 1f))
val GLOW = 0.35f
val GHOST = 0.35f
val NEXT_X = 11f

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
var touchOn = false
val taps = mutableListOf<String>()
var flashRows: List<Int> = emptyList()
var flashTimer = 0f
var popupTimer = 0f
var levelUpTimer = 0f
var shake = 0f
var shakeTime = 0f
var cameraHome: Vector3f? = null
lateinit var pool: List<ScriptEntity>
var ghosts: List<ScriptEntity> = emptyList()
var nexts: List<ScriptEntity> = emptyList()
var flashes: List<ScriptEntity> = emptyList()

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

/** The saved best score; the slot is read once per run, when no scene has read it yet. */
fun savedBest(ctx: ScriptContext): Int {
    val data = ctx.saves.data
    if (data[BEST_KEY] == null && ctx.saves.exists(SLOT)) ctx.saves.load(SLOT)
    return data[BEST_KEY] as? Int ?: 0
}

fun hud(ctx: ScriptContext) {
    text(ctx, "ScoreText")?.args = listOf("$score")
    text(ctx, "LinesText")?.args = listOf("$lines")
    text(ctx, "LevelText")?.args = listOf("${level()}")
    text(ctx, "BestText")?.args = listOf("${maxOf(best, score)}")
    listOf("PausedText", "PausedHintText").forEach { text(ctx, it)?.visible = paused && !gameOver }
    text(ctx, "PausedHintText")?.key = if (touchOn) "blocks.paused.hint.touch" else "blocks.paused.hint"
    listOf("GameOverText", "FinalScoreText").forEach { text(ctx, it)?.visible = gameOver }
    text(ctx, "RestartText")?.visible = gameOver && !touchOn
    text(ctx, "FinalScoreText")?.args = listOf("$score", "$lines")
    ctx.scene.find("Shade")?.transform?.position?.y = if (gameOver || paused) (ROWS - 1) / 2f else HIDDEN_Y
    ctx.scene.find("Instructions")?.getComponent(ScriptUiElement::class)?.visible = !touchOn
    ctx.scene.find("TouchPad")?.getComponent(ScriptUiElement::class)?.visible = touchOn && !gameOver
}

/** After a successful move or rotation on the ground the lock wait restarts (a limited number of times). */
fun moved() {
    if (onGround() && lockResets < MAX_LOCK_RESETS) { lockTimer = 0f; lockResets++ }
}

fun endGame(ctx: ScriptContext) {
    gameOver = true
    gameOverTimer = 0f
    val newBest = score > best
    if (newBest) best = score
    ctx.saves.data[BEST_KEY] = best
    ctx.saves.data[LAST_KEY] = listOf(score, lines, level(), if (newBest) 1 else 0)
    if (newBest) ctx.saves.save(SLOT)
    ctx.log.info("gameover score=$score lines=$lines best=$best")
    ctx.events.emit("blocks.gameover", score)
    sfx(ctx, "SfxOver")
    shake = 0.5f
    hud(ctx)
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
    if (!fits(cells, px, py)) endGame(ctx)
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
    taps.clear()
    flashTimer = 0f
    popupTimer = 0f
    levelUpTimer = 0f
    next = draw()
    ctx.log.info("start score=0 best=$best")
    spawn(ctx)
    hud(ctx)
}

fun popup(ctx: ScriptContext, cleared: Int) {
    text(ctx, "ClearText")?.let {
        it.key = "blocks.clear.$cleared"
        it.color = CLEAR_COLORS[cleared]
        it.visible = true
    }
    popupTimer = POPUP_SECONDS
}

fun lock(ctx: ScriptContext) {
    cells.forEach { (cx, cy) -> board.getOrNull(py + cy)?.set(px + cx, shape + 1) }
    val full = (0 until ROWS).filter { r -> board[r].all { it != 0 } }
    val cleared = full.size
    if (cleared > 0) {
        val levelBefore = level()
        board = (List(cleared) { IntArray(COLS) } + board.filter { row -> row.any { it == 0 } }).toTypedArray()
        lines += cleared
        score += LINE_SCORES[cleared] * levelBefore
        flashRows = full
        flashTimer = FLASH_SECONDS
        popup(ctx, cleared)
        ctx.log.info("score=$score lines=$lines level=${level()}")
        ctx.events.emit("blocks.score", score)
        sfx(ctx, if (cleared == 4) "SfxQuad" else "SfxClear")
        if (cleared == 4) shake = maxOf(shake, 0.35f)
        if (level() > levelBefore) {
            levelUpTimer = POPUP_SECONDS * 1.5f
            text(ctx, "LevelUpText")?.let { it.args = listOf("${level()}"); it.visible = true }
            sfx(ctx, "SfxLevel")
        }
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
    shake = maxOf(shake, 0.12f)
    lock(ctx)
}

/** One row down at once, as a tap on the touch pad's Down: a point, like a soft drop. */
fun stepDown(ctx: ScriptContext) {
    if (fits(cells, px, py + 1)) { py++; score++; fallTimer = 0f; hud(ctx) }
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

/** Taps on the touch pad since the last frame, played as the matching actions. */
fun touches(ctx: ScriptContext) {
    val tapped = taps.toList()
    taps.clear()
    if (gameOver) return
    for (name in tapped) {
        if (name == "TouchPause") { paused = !paused; hud(ctx); continue }
        if (paused || gameOver) continue
        when (name) {
            "TouchLeft" -> shift(ctx, -1)
            "TouchRight" -> shift(ctx, 1)
            "TouchDown" -> stepDown(ctx)
            "TouchRotate" -> rotate(ctx, clockwise = true)
            "TouchDrop" -> hardDrop(ctx)
        }
    }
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
    // The next piece, centred in its box
    val shown = SHAPES[next]
    val midX = (shown.minOf { it.first } + shown.maxOf { it.first }) / 2f
    val midY = (shown.minOf { it.second } + shown.maxOf { it.second }) / 2f
    nexts.forEachIndexed { k, n ->
        val (cx, cy) = shown[k]
        if (gameOver) hide(n) else place(n, NEXT_X + cx - midX, 13.5f - (cy - midY), COLORS[next], GLOW)
    }
}

/** Flash bars, popups and the camera shake, which run on while paused too. */
fun effects(ctx: ScriptContext, dt: Float) {
    flashTimer = maxOf(0f, flashTimer - dt)
    flashes.forEachIndexed { k, bar ->
        val row = flashRows.getOrNull(k)
        if (flashTimer <= 0f || row == null) hide(bar)
        else {
            bar.transform.position.set(0f, boardY(row), 0.6f)
            bar.transform.scale.y = 0.5f * flashTimer / FLASH_SECONDS
        }
    }
    popupTimer = fade(ctx, "ClearText", popupTimer, dt)
    levelUpTimer = fade(ctx, "LevelUpText", levelUpTimer, dt)
    val home = cameraHome ?: return
    shakeTime += dt
    shake = maxOf(0f, shake - dt * 1.6f)
    ctx.scene.find("Camera")?.transform?.position?.set(
        home.x + shake * Math.sin(shakeTime * 61.0).toFloat() * 0.6f,
        home.y + shake * Math.sin(shakeTime * 47.0).toFloat(),
        home.z,
    )
}

/** Counts [timer] down and fades the text out over its last 0.4 s; returns the new timer. */
fun fade(ctx: ScriptContext, name: String, timer: Float, dt: Float): Float {
    if (timer <= 0f) return 0f
    val left = maxOf(0f, timer - dt)
    text(ctx, name)?.let {
        val c = it.color
        it.color = Vector4f(c.x, c.y, c.z, minOf(1f, left / 0.4f))
        if (left <= 0f) it.visible = false
    }
    return left
}

onCreate { ctx ->
    rng = Random(ctx.properties["seed"]?.toLongOrNull() ?: System.nanoTime())
    pool = (0 until POOL).map { ctx.scene.find("Cell_$it") ?: error("Missing Cell_$it") }
    ghosts = (0 until 4).mapNotNull { ctx.scene.find("Ghost_$it") }
    nexts = (0 until 4).mapNotNull { ctx.scene.find("Next_$it") }
    flashes = (0 until 4).mapNotNull { ctx.scene.find("Flash_$it") }
    cameraHome = ctx.scene.find("Camera")?.transform?.position?.let { Vector3f(it) }
    best = savedBest(ctx)
    touchOn = ctx.saves.data[TOUCH_KEY] == true
    ctx.events.on("ui.clicked") { payload ->
        (payload as? ScriptUiClick)?.entity?.name?.takeIf { it.startsWith("Touch") }?.let { taps += it }
    }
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
        touches(ctx)
        if (!paused && !gameOver) {
            horizontal(ctx, dt)
            if (input.wasActionPressed(ROTATE)) rotate(ctx, clockwise = true)
            if (input.wasActionPressed(ROTATE_BACK)) rotate(ctx, clockwise = false)
            if (input.wasActionPressed(HARD_DROP)) hardDrop(ctx) else if (!gameOver) gravity(ctx, dt)
        }
    }
    effects(ctx, dt)
    render()
}
