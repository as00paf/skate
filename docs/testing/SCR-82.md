# SCR-82: Lua and TypeScript scripts are checked in their own language

1. Open a correct `.lua` script and a correct `.ts` script in the **Script Editor**: the list says **No errors**. In Lua, `--` comments,
   `[[ ]]` strings and words such as `local` and `end` have colours; in TypeScript, `const`, `function` and back-quoted text do.
2. In the Lua script, write `local x =` on a line of its own and click **Check**: one Lua error, at that line or the next one that Lua reads.
3. In the TypeScript script, write `const x = ;` and click **Check**: `Expression expected.` at that line.
4. Type `ctx.` in either: suggestions in that language come up.

The script in [EDT-310](EDT-310.md) runs steps 1 to 3 on ready-made files.
