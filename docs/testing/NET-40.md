# NET-40: the host's view of other players, reloading a scene, and pausing online

You need a game exported with this engine version, with a **Network Identity** object of **Owner** authority that a
player drives (CrashBang: the GTs). Start it twice on one computer, or on two. In the first, host; in the second, join.

1. **Host view.** On the second game, drive the object at a steady speed and look at it on the host.
   - It moves smoothly. Before, it showed its new place for one frame in three and jumped back.
2. **Pause menu.** During the match, open the pause menu on the host, and wait 10 seconds.
   - The menu shows, and the host's own player stops reacting to the keys.
   - The second game goes on: its clock runs and it can drive. The host sees the object move behind the menu.
   - Close the menu: the host plays on. Do the same with the menu open on the second game.
3. **Same scene again.** This needs a script that calls `ctx.net.loadScene` with the name of the scene that is running
   (a rematch).
   - Both games load it again, every networked object is at its start place, and they still follow their owner.
4. **Single player.** Leave the online game and play alone. Open the pause menu.
   - The game freezes as before, and goes on when you close it.

Automatic: `NetHostViewTest` (1), `EngineScriptGameTest` (2 and 4), `PackedGameNetTest`, `NetSessionOwnerTest` and
`SceneRunOpTest` (3). The steps with real windows were not run by the agent.
