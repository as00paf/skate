# SCR-71: player name when joining, failure cause in scripts

## What changed

- `ctx.net.join`, `joinAddress`, `joinGame` and `joinLobby` take options after the code, address, game or lobby id:
  `name`, the player's name for that game. Without it the name is chosen as before.
- `ctx.net.failureCause` is the stable code of the last failure (`hostUnreachable`, `hostLeft`, ...), beside the text in
  `ctx.net.failure`. It is null before any failure and after `ctx.net.leave()`.
- The same in Kotlin, Lua and TypeScript.

## Covered by headless tests (run by the agent)

- `ScriptNetJoinOptionsTest`: each join call, with and without options, and `failureCause`, in the three languages, over
  a mocked session.
- `ScriptNetTest`: a client that joins by address with a name; the host lists it under that name.

## Manual check (one computer)

The Feature Showcase's **Online** area shows the name and the cause without any script to write: `SMP-66.md`. The steps
below check the calls from a script of your own.

1. In a project without Steam, add an empty object to the main scene with a Script component pointing to a new file
   `Assets/Scripts/Join.lua`:
   ```lua
   function onCreate(ctx)
     ctx.events.on("net.hosted", function() ctx.log.info("HOSTING") end)
     ctx.events.on("net.connected", function() ctx.log.info("CONNECTED as " .. ctx.net.localPlayer.name) end)
     ctx.events.on("net.playerJoined", function(p) ctx.log.info("JOINED " .. ctx.net.player(p.id).name) end)
     ctx.events.on("net.failed", function() ctx.log.warn("CAUSE " .. ctx.net.failureCause) end)
     ctx.events.on("net.disconnected", function() ctx.log.warn("CAUSE " .. ctx.net.failureCause) end)
   end
   function onUpdate(ctx, dt)
     if ctx.input.isKeyPressed(72) then ctx.net.host({ name = "Hostess" }) end
     if ctx.input.isKeyPressed(74) then ctx.net.joinAddress("127.0.0.1", { name = "Ada" }) end
     if ctx.input.isKeyPressed(76) then
       ctx.net.leave()
       ctx.log.info("LEFT, cause " .. tostring(ctx.net.failureCause))
     end
   end
   ```
2. Export the project for desktop. Press Play in the editor, click the game view and press **J** with no host running.
   After about 5 seconds the Console shows `CAUSE hostUnreachable`.
3. Press **L**. The Console shows `LEFT, cause nil`.
4. Press **H**. The Console shows `HOSTING`. Allow private networks if Windows asks.
5. Start the exported game and press **J** in it. The editor's Console shows `JOINED Ada`.
6. Press **L** in the exported game, then in the editor. In the editor the Console shows `LEFT, cause nil`.

`join` by code needs the online service or Steam; `joinGame` and `joinLobby` need two Steam accounts. For these the
tests above check only what the script passes to the session.
