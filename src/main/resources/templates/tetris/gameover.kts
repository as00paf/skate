// Game over screen: the tetris.restart action returns to the open scene "Game", which restarts the game script.
val RESTART = "tetris.restart"

onUpdate { ctx, _ ->
    if (ctx.input.wasActionPressed(RESTART)) ctx.scene.load("Game")
}
