# CLI-13: MCP config on Windows, installed-tool docs, AI files on by default

- **MCP config per platform.** The project AI kit writes `.mcp.json` and `.vscode/mcp.json` with
  `"command": "cmd", "args": ["/c", "skate-mcp"]` on Windows (the installed `skate-mcp` is a `.bat` file, which an
  MCP client cannot start without `cmd`), and `"command": "skate-mcp"` on Linux and macOS. `project.updateAiFiles`
  renders for the platform it runs on too. The golden copy in `docs/ai-kit` shows the Linux/macOS form; its README
  says what Windows gets.
- **Docs intros.** `docs/cli.md` and `tools/mcp/README.md` now start from the installed tools (the editor install's
  `bin` folder, `add-to-path`), not from Gradle in the repository root. The MCP README shows both client configs.
- **AI files on by default.** `project.create` (CLI and MCP) writes the AI files unless `includeAiFiles` is false;
  `skate create` writes them unless `--no-ai-files` (`--ai-files` is still accepted). `skate sample` still makes
  samples without them.

## A. Automated checks

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.templates.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0. `AiKitSyncTest.AiKit_McpConfigs_StartTheInstalledServer_ThroughCmdOnWindows` renders the kit
   for both platforms: on Windows both configs say `cmd` with `["/c", "skate-mcp"]`, elsewhere `skate-mcp` with no
   `args`, and no other file differs.
2. `tools/herdr/build.sh test --module tools:cli`. Expected: exit 0; `CreateTemplatesTest` checks that `skate create`
   turns AI files on by default and off with `--no-ai-files`; `docs/cli.md` is current.
3. `tools/herdr/build.sh test --module tools:mcp`. Expected: exit 0; `KitGapsToolsTest` creates a project through
   `project_create` with no `includeAiFiles` and finds `AGENTS.md` and a `.mcp.json` whose command is `cmd` on
   Windows; `tools/mcp/README.md` is current.

## B. With the installed tools (not run by the agent: needs an editor install on the PATH, see docs/testing/TLG-94.md)

1. In a new terminal outside the repository: `skate create KitTry --dir %TEMP%`. Expected: `%TEMP%\KitTry` holds
   `AGENTS.md`, `CLAUDE.md`, `.claude\`, `.github\` and `.mcp.json`.
2. Open `%TEMP%\KitTry\.mcp.json`. Expected:
   `{"mcpServers": {"skate": {"command": "cmd", "args": ["/c", "skate-mcp"]}}}` (pretty-printed). Same command and
   args in `.vscode\mcp.json`, under `servers` with `"type": "stdio"`.
3. Open `%TEMP%\KitTry` in Claude Code and run `/mcp`. Expected: the `skate` server is connected and lists tools.
   In VS Code with Copilot agent mode, the `skate` server from `.vscode\mcp.json` starts.
4. `skate create NoKit --dir %TEMP% --no-ai-files`. Expected: no `AGENTS.md` or `.mcp.json` in `%TEMP%\NoKit`.
5. Read the top of `docs/cli.md` and `tools/mcp/README.md`. Expected: they describe the installed `skate` and
   `skate-mcp` and `add-to-path`; Gradle appears only for building from an engine checkout.
