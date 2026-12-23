// Feature Showcase: Online station (ctx.net, ctx.leaderboards). A race down two lanes for two players.
// - Open "Online" in the area list. One game presses Host; the other types the host's address (127.0.0.1 on the same
//   computer, else an address the host's panel shows) or its join code, and presses Join.
// - The name field is the "name" option of host, join and joinAddress; empty, the engine picks the name. The panel lists
//   the players by lane, from ctx.net.players. After a failure the status shows the text of ctx.net.failureCause.
// - Start race (button or O): the host runs the countdown and shares it with ctx.net.shared ("phase", "startAt",
//   "winner"), so every player sees the same one. A client's Start asks the host with the message "online.start".
// - Hold U to run. The host reads each player's input (ctx.net.input(id): U is the project's net action
//   showcase.online.run) and moves both racers. Their Transform replicates (Network Identity), and so do the Racer
//   fields progress and finishMs (Code/OnlineRacer.lua).
// - At the finish each game submits its own player's time to the board showcase.online.race. Offline, or without the
//   online service, it is the local board and the panel says "Local".
// Alone (offline, or hosting with nobody joined), lane 2 is a pacer, so there is someone to race.
// Parameters (select [Online] Station, Script component):
// @param runSpeed: Float = 4
// @param pacerSpeed: Float = 2.5
import kotlin.math.ceil

val racerNames = listOf("[Online] Racer 1 (host)", "[Online] Racer 2 (player 2 or pacer)")
val board = "showcase.online.race"
val trackHalf = 4f
val countdownSeconds = 3.0

// The race as the host runs it; clients read it from ctx.net.shared.
var phase = "lobby"
var startAt = 0.0
var winner = 0
var clock = 0.0
var lastStatus = ""
var listening = false
var submitted = false

fun now(ctx: ScriptContext) = if (ctx.net.isOnline) ctx.net.time else clock

fun racer(ctx: ScriptContext, lane: Int) = ctx.scene.find(racerNames[lane])

fun number(value: Any?) = (value as? Number)?.toDouble() ?: 0.0

fun text(ctx: ScriptContext, name: String) = ctx.scene.find(name)?.getComponent<ScriptUiText>()

/** The local player's lane: the host runs lane 1, the first player who joined lane 2. */
fun myLane(ctx: ScriptContext) = ctx.net.players.indexOfFirst { it.isLocal }.coerceAtLeast(0)

fun seconds(ms: Int) = "${ms / 1000}.${(ms % 1000 / 10).toString().padStart(2, '0')}"

fun publish(ctx: ScriptContext) {
    if (!ctx.net.isOnline || !ctx.net.isHost) return
    ctx.net.shared["phase"] = phase
    ctx.net.shared["startAt"] = startAt
    ctx.net.shared["winner"] = winner
}

fun setPhase(ctx: ScriptContext, next: String) {
    phase = next
    publish(ctx)
}

fun resetRacers(ctx: ScriptContext) {
    val station = ctx.entity.transform.position
    for (lane in racerNames.indices) {
        val r = racer(ctx, lane) ?: continue
        r.data("Racer")?.apply { this["progress"] = 0.0; this["finishMs"] = 0.0 }
        r.transform.position.x = station.x - trackHalf
    }
}

/** Host only: back to the start line (also mid-race, when a player stopped), then a countdown everyone sees. */
fun start(ctx: ScriptContext) {
    if (!ctx.net.isHost || phase == "countdown") return
    resetRacers(ctx)
    winner = 0
    startAt = now(ctx) + countdownSeconds
    setPhase(ctx, "countdown")
}

fun refreshBoard(ctx: ScriptContext) {
    ctx.leaderboards.top(board, 5) { result ->
        text(ctx, "OnlineBoardTitle")?.key = if (result.online) "showcase.online.board.online" else "showcase.online.board.local"
        for (i in 0 until 5) {
            val row = text(ctx, "OnlineRow${i + 1}") ?: continue
            val entry = result.entries.getOrNull(i)
            if (entry == null) {
                row.key = "showcase.online.row.empty"
                row.args = emptyList()
            } else {
                row.key = "showcase.online.row"
                row.args = listOf(entry.rank.toString(), plain(entry.name.ifBlank { "-" }), seconds(entry.score))
            }
        }
    }
}

fun typed(ctx: ScriptContext, field: String) =
    ctx.scene.find(field)?.getComponent<ScriptUiTextInput>()?.text?.trim().orEmpty()

/** A player's text as a UI argument: "@" would start a string key, "@@" shows "@". */
fun plain(value: String) = if (value.startsWith("@")) "@$value" else value

fun join(ctx: ScriptContext) {
    val typed = typed(ctx, "OnlineAddress")
    val options = mapOf("name" to typed(ctx, "OnlineName"))
    // An address has dots or colons; a join code is 6 letters and digits.
    when {
        typed.isEmpty() -> ctx.net.joinAddress("127.0.0.1", options)
        typed.contains('.') || typed.contains(':') -> ctx.net.joinAddress(typed, options)
        else -> ctx.net.join(typed, options)
    }
}

fun showPanel(ctx: ScriptContext, show: Boolean) {
    ctx.scene.find("[Online] Panel canvas")?.getComponent(ScriptUiElement::class)?.visible = show
}

onCreate { ctx ->
    ctx.events.on("ui.clicked") { click ->
        val name = (click as? ScriptUiClick)?.entity?.name ?: return@on
        when (name) {
            "Focus_online" -> showPanel(ctx, true)
            "OnlineClose" -> showPanel(ctx, false)
            "OnlineHost" -> ctx.net.host(
                mapOf("maxPlayers" to 2, "visibility" to "code", "name" to typed(ctx, "OnlineName")),
            )
            "OnlineJoin" -> join(ctx)
            "OnlineLeave" -> ctx.net.leave()
            "OnlineStart" -> if (ctx.net.isHost) start(ctx) else ctx.net.send("online.start")
            else -> if (name.startsWith("Focus_")) showPanel(ctx, false)
        }
    }
    refreshBoard(ctx)
}

onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed("showcase.online.start")) {
        if (ctx.net.isHost) start(ctx) else ctx.net.send("online.start")
    }
    val status = ctx.net.status
    if (status != lastStatus) {
        lastStatus = status
        // A new session (hosting, joined, left) starts from the lobby; the host shares it with the players.
        if (ctx.net.isHost) {
            phase = "lobby"
            winner = 0
            resetRacers(ctx)
            publish(ctx)
        }
        if (ctx.net.isOnline && !listening) {
            listening = true
            ctx.net.on("online.start") { _, _ -> start(ctx) }
        }
    }
    if (!ctx.net.isHost) {
        phase = ctx.net.shared["phase"] as? String ?: "lobby"
        startAt = number(ctx.net.shared["startAt"])
        winner = number(ctx.net.shared["winner"]).toInt()
    }
    if (phase == "countdown") submitted = false

    // Each game submits its own player's time, once per race, when its racer's finishMs arrives.
    val mine = racer(ctx, myLane(ctx).coerceAtMost(racerNames.size - 1))
    val finishMs = number(mine?.data("Racer")?.get("finishMs")).toInt()
    if (finishMs > 0 && !submitted && myLane(ctx) < racerNames.size) {
        submitted = true
        ctx.leaderboards.submit(board, finishMs) { refreshBoard(ctx) }
    }

    val players = ctx.net.players
    val cause = ctx.net.failureCause
    text(ctx, "OnlineStatus")?.apply {
        // A game that ended under the player is offline again, with a cause.
        key = if (status == "offline" && cause != null) "showcase.online.status.ended" else "showcase.online.status.$status"
        args = when {
            cause != null -> listOf("@showcase.online.cause.$cause", cause)
            status == "hosting" ->
                listOf(players.size.toString(), ctx.net.code ?: ctx.net.addresses.firstOrNull() ?: "127.0.0.1")
            else -> listOf(players.size.toString())
        }
    }
    for (lane in racerNames.indices) {
        text(ctx, "OnlinePlayer${lane + 1}")?.apply {
            val player = players.getOrNull(lane)
            key = if (player == null) "showcase.online.player.pacer" else "showcase.online.player"
            args = listOf((lane + 1).toString()) + listOfNotNull(player?.let { plain(it.name.ifBlank { "-" }) })
        }
    }
    text(ctx, "OnlinePhase")?.apply {
        key = "showcase.online.phase.$phase"
        args = when (phase) {
            "countdown" -> listOf(ceil(startAt - now(ctx)).toInt().coerceAtLeast(1).toString())
            "done" -> listOf(winner.toString())
            else -> emptyList()
        }
    }
}

onFixedUpdate { ctx, dt ->
    clock += dt
    if (!ctx.net.isHost) return@onFixedUpdate
    val t = now(ctx)
    if (phase == "countdown" && t >= startAt) setPhase(ctx, "race")
    if (phase != "race") return@onFixedUpdate
    val runSpeed = (ctx.properties["runSpeed"]?.toFloatOrNull() ?: 4f).coerceIn(0f, 20f)
    val pacerSpeed = (ctx.properties["pacerSpeed"]?.toFloatOrNull() ?: 2.5f).coerceIn(0f, 20f)
    val players = ctx.net.players
    val station = ctx.entity.transform.position
    var finished = 0
    for (lane in racerNames.indices) {
        val r = racer(ctx, lane) ?: continue
        val data = r.data("Racer") ?: continue
        if (number(data["finishMs"]) > 0.0) {
            finished++
            continue
        }
        val player = players.getOrNull(lane)
        val speed = when {
            player != null -> if ((ctx.net.input(player.id)?.action("showcase.online.run") ?: 0f) > 0.5f) runSpeed else 0f
            players.size < 2 -> pacerSpeed
            else -> 0f
        }
        val progress = (number(data["progress"]) + speed * dt).coerceAtMost(2.0 * trackHalf)
        data["progress"] = progress
        r.transform.position.x = station.x - trackHalf + progress.toFloat()
        if (progress >= 2.0 * trackHalf) {
            data["finishMs"] = ((t - startAt) * 1000.0).coerceAtLeast(1.0).toInt().toDouble()
            if (winner == 0) winner = lane + 1
            finished++
        }
    }
    if (finished == racerNames.size) setPhase(ctx, "done")
}
