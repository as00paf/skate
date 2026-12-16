# SCR-38: UiText in Lua and TypeScript; ctx.scene.destroy in project-script systems

What changed (found by SMP-9):

- Lua: `entity.getComponent("UiText")` returned nil. It now returns a table with `key`, `args` (a 1-based list),
  `color` (`{ x, y, z, w }`; a field write such as `color.y = 0.5` stores it) and `visible`.
- TypeScript: `getComponent("UiText")` returned an opaque host object (`t.args` was undefined). It now returns the
  same shape (`args` is an array).
- Project-script systems (`hooks.system`): `ctx.scene.destroy(e)` always returned false. It now returns true and
  removes the entity with its children once the system's step has run (false for the scene root or an entity no
  longer in the scene, as in entity scripts).

## Covered by headless tests (run by the agent)

- `ScriptUiTextTest`: a Lua and a TypeScript script read a UI Text (`key`, `args[1]`/`args[0]`, `color.w`), then set
  its key, args, color and visibility; the `UITextComponent` and its `UIElementComponent` change. A field write on
  `color` stores the color in both languages.
- `ProjectScriptsTest.LuaProjectSystem_DestroysEntities` / `TypeScriptProjectSystem_DestroysEntities`: a system
  destroys each entity with its component; `destroy` returns true, the entity and its child leave the scene, and the
  system finds nothing on the next frame.

## Manual check in the editor (not run by the agent)

1. Open a project with a UI canvas holding a UI Text named `Score` (string key `hud.score`, e.g. `Score: {0}`).
2. Add `Code/hud.lua`:
   ```lua
   function register(hooks)
     hooks.component("Gem", { points = 1 })
     hooks.system("collect", { "Gem" }, function(ctx, dt)
       for _, e in ipairs(ctx.entities) do
         if ctx.scene.destroy(e) then
           local t = ctx.scene.find("Score").getComponent("UiText")
           t.args = { "1" }
         end
       end
     end)
   end
   ```
3. Add a `Gem` component to a cube (Inspector > Add Component > Gem), then press Play.
4. Expected: the cube disappears in the first frame, the label shows `Score: 1`, and the console shows no error.
