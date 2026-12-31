// FPS arena as a Skate Kotlin script. Attach it to one entity of the Arena scene.
// The player ("Player"), its gun and the enemies are engine components: the first-person camera looks and aims, the
// gun's Attack fires on fps.fire, and each enemy's AI finds, chases and attacks the player on the baked navigation.
// This script only runs the game around them:
//   - the start: the game waits until the player moves, fires or the how-to-play panel closes. Wave 1 stands in the
//     arena on the player's side (its Faction in the inspector is "player"), so it attacks nobody before that;
//   - waves: the enemies are named Enemy_<wave>_<n>. A later wave waits in the holding
//     pen below the floor until the wave before it is down; then each of its enemies is put on a spawn point and
//     told where the player is;
//   - the score (KILL_POINTS per enemy, WAVE_BONUS per wave cleared) and the timer;
//   - the HUD: health, score, wave, enemies left, time (the engine's ammo counter and crosshair show the weapon);
//   - the end: every wave down wins, the player's death loses;
//   - fps.restart (Backspace, gamepad Y) restarts the arena at any time, as the pause menu's Restart does;
//   - fps.range (T, gamepad Back) goes to the target range, the scene Range (range.kts), until wave 1 is sent.

import kotlin.math.abs
import org.joml.Vector3f

val RESTART = "fps.restart"
val RANGE = "fps.range"
val RANGE_SCENE = "Range"
val PLAYER = "Player"
val PANEL = "InstructionsPanel"
val ENEMY_FACTION = "enemy"
/** How far a stick or key pushes the player before it counts as a move. */
val MOVED = 0.2f
/** Enemies per wave; the template builds Enemy_<wave>_0 up to Enemy_<wave>_<size - 1>. */
val WAVE_SIZES = listOf(3, 5, 8)
/** Where a wave's n-th enemy enters (feet), as in the template. */
val SPAWNS = listOf(
    Vector3f(-12f, 0f, 12f), Vector3f(12f, 0f, 12f), Vector3f(0f, 2.5f, 12f), Vector3f(-6f, 0f, 7f),
    Vector3f(6f, 0f, 7f), Vector3f(-13f, 0f, 1f), Vector3f(13f, 0f, 1f), Vector3f(0f, 0f, 7f),
)
val KILL_POINTS = 100
val WAVE_BONUS = 250
/** Seconds before wave 1 is sent at the player, and between two waves. */
val FIRST_WAVE_DELAY = 2f
val WAVE_DELAY = 4f
/** Seconds the "fight!" banner stays up once a wave is sent in. */
val BANNER_TIME = 2f

var started = false
/** 1-based. */
var wave = 1
/** Seconds left before the current wave is sent in. */
var delay = FIRST_WAVE_DELAY
var released = false
var sinceRelease = 0f
var score = 0
var time = 0f
val down = mutableSetOf<String>()
var won = false
var lost = false

fun enemyName(w: Int, i: Int) = "Enemy_${w}_$i"

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent(ScriptUiText::class)

fun panelShown(ctx: ScriptContext) = text(ctx, PANEL)?.visible == true

fun moves(ctx: ScriptContext) = listOf("moveX", "moveY").any { abs(ctx.input.action(it)) > MOVED }

fun format(t: Float): String {
    val s = t.toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Removed (5 s after its death) or dead. */
fun isDown(enemy: ScriptEntity?): Boolean = enemy == null || enemy.getComponent(ScriptAi::class)?.state == "DEAD"

/** The player's health, or null without a player (or without its HealthComponent). */
fun playerHealth(player: ScriptEntity?): ScriptHealth? = player?.getComponent(ScriptHealth::class)

/** Puts the current wave on the spawns (wave 1 is already there) and sends it at the player. */
fun release(ctx: ScriptContext, player: ScriptEntity?) {
    for (i in 0 until WAVE_SIZES[wave - 1]) {
        val enemy = ctx.scene.find(enemyName(wave, i)) ?: continue
        if (wave > 1) {
            val spawn = Vector3f(SPAWNS[i % SPAWNS.size]).add(0f, 0.05f, 0f)
            enemy.getComponent(ScriptRigidBody::class)?.teleport(spawn, Vector3f(0f, 180f, 0f))
        }
        enemy.getComponent(ScriptAi::class)?.let { ai ->
            ai.faction = ENEMY_FACTION
            if (player != null) ai.alert(player)
        }
    }
    released = true
    sinceRelease = 0f
}

/** Scores the enemies of the waves sent so far that went down since the last frame, and takes them off the map. */
fun countKills(ctx: ScriptContext) {
    for (w in 1..wave) {
        if (w == wave && !released) continue
        for (i in 0 until WAVE_SIZES[w - 1]) {
            val name = enemyName(w, i)
            if (name !in down && isDown(ctx.scene.find(name))) {
                down += name
                ctx.scene.find("Map_$name")?.active = false
                score += KILL_POINTS
            }
        }
    }
}

fun left(): Int = (0 until WAVE_SIZES[wave - 1]).count { enemyName(wave, it) !in down }

onCreate { ctx ->
    started = false
    ctx.events.on("weapon.fired") { started = true }
    wave = 1
    delay = FIRST_WAVE_DELAY
    released = false
    sinceRelease = 0f
    score = 0
    time = 0f
    down.clear()
    won = false
    lost = false
}

onUpdate { ctx, dt ->
    // Reloads the scene once this frame is done (enemies, health and this script's state start over).
    if (ctx.input.wasActionPressed(RESTART)) ctx.scene.restart()
    // A scene that is left stays as it is, so only an arena without a fight can be left.
    if (wave == 1 && !released && ctx.input.wasActionPressed(RANGE)) ctx.scene.load(RANGE_SCENE)
    val player = ctx.scene.find(PLAYER)
    if (moves(ctx) || !panelShown(ctx)) started = true

    if (started && !won && !lost) {
        time += dt
        if (!released) {
            delay -= dt
            if (delay <= 0f) release(ctx, player)
        } else {
            sinceRelease += dt
        }
        countKills(ctx)
        if (released && left() == 0) {
            score += WAVE_BONUS
            if (wave >= WAVE_SIZES.size) {
                won = true
            } else {
                wave++
                released = false
                delay = WAVE_DELAY
            }
        }
        if (!won && playerHealth(player)?.dead == true) lost = true
        // The end text needs the room of the how-to-play panel.
        if (won || lost) text(ctx, PANEL)?.visible = false
    }

    playerHealth(player)?.let { text(ctx, "HealthText")?.args = listOf("${it.current.coerceAtLeast(0f).toInt()}") }
    text(ctx, "ScoreText")?.args = listOf("$score")
    text(ctx, "WaveText")?.args = listOf("$wave", "${WAVE_SIZES.size}")
    text(ctx, "EnemiesText")?.args = listOf("${left()}")
    text(ctx, "TimeText")?.args = listOf(format(time))
    text(ctx, "HintText")?.let { hint ->
        when {
            won -> { hint.key = "fps.won"; hint.args = listOf(format(time), "$score"); hint.visible = true }
            lost -> { hint.key = "fps.lost"; hint.args = listOf("$wave", "$score"); hint.visible = true }
            !started -> { hint.key = "fps.ready"; hint.args = emptyList(); hint.visible = true }
            !released && wave > 1 -> { hint.key = "fps.incoming"; hint.args = listOf("$wave"); hint.visible = true }
            !released || sinceRelease < BANNER_TIME -> { hint.key = "fps.fight"; hint.args = listOf("$wave"); hint.visible = true }
            else -> hint.visible = false
        }
    }
}
