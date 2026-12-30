// Feature Showcase: local co-op, one gamepad per player. Player 1's gamepad (the first one plugged
// in) moves the red cube, player 2's (the second one) the blue cube, through the project actions showcase.coop.x and
// showcase.coop.y (D-pad; rebind them in Key Bindings). ctx.input.player(n) reads only player n's gamepad: the
// keyboard belongs to no player, so it moves neither cube. Unplug a pad and its cube stops and turns grey; plug it
// back in and the same cube moves again.
// Parameters (select [Co-op] Station, Script component):
// @param speed: Float = 2.5

val cubes = listOf("[Co-op] Cube: player 1 (red)", "[Co-op] Cube: player 2 (blue)")
val colors = listOf(Vector4f(0.9f, 0.25f, 0.2f, 1f), Vector4f(0.2f, 0.45f, 0.95f, 1f))
val unplugged = Vector4f(0.45f, 0.45f, 0.45f, 1f)
/** How far a cube's centre may go from the station (the pad's centre), in metres: the pad minus the cube's half size, and minus the sign at the front edge. */
val halfX = 2.6f
val halfZ = 1.6f
val frontZ = 1.45f

var shownCount = -1
val shownConnected = BooleanArray(cubes.size) { true }

onFixedUpdate { ctx, dt ->
    val speed = (ctx.properties["speed"]?.toFloatOrNull() ?: 2.5f).coerceIn(0f, 20f)
    val centre = ctx.entity.transform.position
    cubes.forEachIndexed { player, name ->
        val cube = ctx.scene.find(name) ?: return@forEachIndexed
        val pad = ctx.input.player(player)
        if (pad.isConnected != shownConnected[player]) {
            shownConnected[player] = pad.isConnected
            cube.getComponent<ScriptMaterial>()?.color = if (pad.isConnected) colors[player] else unplugged
        }
        // Stick up (+1) moves away from the start camera, towards -Z.
        val p = cube.transform.position
        p.x = (p.x + pad.action("showcase.coop.x") * speed * dt).coerceIn(centre.x - halfX, centre.x + halfX)
        p.z = (p.z - pad.action("showcase.coop.y") * speed * dt).coerceIn(centre.z - halfZ, centre.z + frontZ)
    }
    if (ctx.input.playerCount != shownCount) {
        shownCount = ctx.input.playerCount
        ctx.scene.find("CoopLabel")?.getComponent<ScriptUiText>()?.args = listOf(shownCount.toString())
    }
}
