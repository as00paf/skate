# NET-39: networked objects replicate after `ctx.net.loadScene` in an exported game

You need a project with two scenes, exported (CrashBang works: see its `docs/testing/CB-6.md` for the export line).
The second scene holds an object with a **Network Identity** whose authority is **Owner**. The game must be exported
again with this engine version: an old export keeps the bug.

1. Start the exported game twice on one computer (`run-game.bat`), or once on each of two computers.
2. In the first, host. In the second, join by the address or code the first one shows.
3. On the host, start the match, so its script calls `ctx.net.loadScene` for the second scene.
   - Both games open the second scene.
   - The host's log has no `setOwner refused: '...' is not replicated`.
4. Move the object on the computer that owns it (in CrashBang: ride the GT). The other computer shows it moving.
5. In CrashBang, go back to the lobby and start a second race: both GTs move on both computers again.

Automatic: `PackedGameNetTest` plays steps 2 to 4 with two games in one process, opening packed scenes as the exported
game does. The steps above, with two real windows, were not run by the agent.
