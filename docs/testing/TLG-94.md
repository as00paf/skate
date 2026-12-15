# TLG-94: `skate` and `skate-mcp` in the editor's distribution, on the PATH

Slice TLG of docs/design/CLI-5.md. The editor's distribution (`gradlew.bat installDist`, `build\install\skate\`) now
holds:

| Path | What |
|---|---|
| `bin\skate-editor.bat` | The editor (was `bin\skate.bat`: that name now belongs to the CLI). |
| `bin\skate.bat` | The CLI (`tools/cli`). |
| `bin\skate-mcp.bat` | The MCP server (`tools/mcp`). |
| `bin\add-to-path.cmd` (+ `.ps1`), `bin/add-to-path.sh` | Puts `bin\` on the user's PATH (Windows: the user `Path` in the registry; Linux and macOS: links in `~/.local/bin`). |
| `lib\` | The editor's jars plus `cli.jar` and `mcp.jar`. |
| `assets\` | The engine's assets (engine defaults, game strings), found from `lib\` by `EngineRoot`. |

The engine no longer finds its assets through the working directory: `EngineRoot` looks above the engine's own code
(an install home, `lib\` beside `assets\`, or a checkout, `settings.gradle` beside `assets\`), and only falls back to
the working directory. `-Dskate.engine.root=<folder>` overrides it. Before, `skate create` from a game's folder failed
with "Could not copy the engine assets (run from the engine folder)", and on Windows a game's own `Assets\` folder
could be taken for the engine's.

## Steps (human)

1. In the repository: `gradlew.bat installDist`. Expect `build\install\skate\bin\` to hold `skate-editor.bat`,
   `skate.bat`, `skate-mcp.bat`, `add-to-path.cmd` and `add-to-path.ps1`; `build\install\skate\assets\` the engine
   assets; `build\install\skate\lib\` among others `cli.jar` and `mcp.jar`.
2. Optional, to test a real install: copy `build\install\skate` to, for example, `C:\Tools\Skate`, and use that copy
   below.
3. Run `bin\add-to-path.cmd`. Expect "Added to the PATH: ...\bin" (and "Removed an older Skate install" if an earlier
   copy was on the PATH). Run it again: "Already on the PATH".
4. Open a **new** terminal in a folder outside the repository, for example `mkdir %TEMP%\skate-try & cd /d %TEMP%\skate-try`:
   - `where skate skate-mcp` lists the two `.bat` files of the install;
   - `skate create Try --dir .` creates `Try\` with `Assets\` (engine defaults copied);
   - `skate validate Try` prints no error and exits 0 (`echo %ERRORLEVEL%`);
   - `skate pack Try` writes `Try\...\game.bin`.
5. MCP server by name: `echo {"jsonrpc":"2.0","id":1,"method":"initialize","params":{}} | cmd /c skate-mcp` prints
   one JSON line with `"serverInfo"`.
6. The editor: `skate-editor` from any folder opens the editor (the editor's own asset browser still reads some
   engine files from the working directory, see NEEDS EDT in the task report).
7. Remove the test entry afterwards if wanted: Windows Settings > "Edit environment variables for your account" >
   Path.

## Covered by headless tests (agent)

- `EngineRootTest`: the install home, a checkout, a checkout's own `installDist`, the property, a game folder's
  `assets\` ignored, the fallback.
- `OutsideRepoCliTest` (tools:cli): `skate create`, `validate` and `pack` in child JVMs whose working directory is a
  temp folder outside the repository; each exits 0.
- `EditorDistributionBuildTest`: the build script's launcher names and main classes (checked against the CLI's and
  MCP's own `mainClass`), `assets\` beside `lib\`, both add-to-path scripts; and `add-to-path.ps1` run against a scratch
  registry key (adds once, keeps `%SystemRoot%` unexpanded, replaces an older Skate bin, idempotent).

Not run by the agent: `installDist` itself (the build queue has no verb for it, and agents never run Gradle), so the
distribution's real content (steps 1, 3 to 6) is unverified; `add-to-path.sh` (no shell on the Windows build host).

## MCP clients on Windows: `skate-mcp` is a `.bat`

The project kit (CLI-7) writes `.mcp.json` and `.vscode/mcp.json` with `"command": "skate-mcp"`. On Windows that name
resolves only to `skate-mcp.bat`, and a batch file is not an executable that `CreateProcess` starts without `cmd.exe`:

- **Claude Code** (native Windows) documents that stdio servers started through a `.cmd` shim (`npx`) need the
  `cmd /c` wrapper. Node does not start `.bat`/`.cmd` files without a shell (since the 2024 fix for CVE-2024-27980
  it refuses to), so `"command": "skate-mcp"` fails there.
- **Codex** (Rust) looks only for `skate-mcp.exe` on the PATH, so it fails too.
- **VS Code** may resolve it, but that is not verified here; `cmd /c` works for it as well.

`cmd /c skate-mcp` finds the `.bat` through the PATH and `PATHEXT`, the server's stdin and stdout pass through, and
the server exits when its stdin closes, so no orphan JVM is left. Recommendation (NEEDS CLI in the report): on Windows
the kit writes `"command": "cmd", "args": ["/c", "skate-mcp"]`, elsewhere `"command": "skate-mcp"`; `skate ai update`
rewrites it for the machine it runs on. A repository shared between Windows and other systems needs one of the two by
hand until native launchers exist (a jpackage `skate-mcp.exe` would make the command the same everywhere, but it
bundles a Java runtime: a separate decision).
