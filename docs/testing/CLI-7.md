# CLI-7: project AI kit (slice CLI-5a)

Checked headless by `AiKitTest`, `AiKitSyncTest` (golden copy `docs/ai-kit/`), `AiKitCommandsTest` (tools:cli) and
`AiKitToolsTest` (tools:mcp). These steps check a real project.

1. Editor: File > New Project, any template, tick **AI files** (still off by default; turning it on by default is the
   EDT slice), create. Or from the CLI: `skate create Demo --dir <folder> --ai-files`.
2. In the new project folder, check these exist: `AGENTS.md`, `CLAUDE.md` (one line, `@AGENTS.md`),
   `.github/copilot-instructions.md`, `.mcp.json`, `.vscode/mcp.json`, `.skate-ai-kit.json`, ten folders
   `.claude/skills/skate-*` (each with `SKILL.md` and a `references/` folder), six
   `.claude/agents/skate-*.md` and six `.github/agents/skate-*.agent.md`.
3. Open `AGENTS.md`: the project name is in the title, and the Skills and Agents tables are filled in (no `{{`).
4. Open `.claude/skills/skate-physics/references/components.md`: `BoxCollider3D` is listed with its fields.
5. `.gitignore` lists `Builds/` and `Captures/`.
6. Optional, Claude Code: open the project folder, run `/agents`; the six `skate-*` agents are listed. The MCP server
   starts only once `skate-mcp` is on the PATH (TLG slice), so the `skate` MCP server may show as failed until then.

Not run by the agent: steps 1 to 6 in the editor and in Claude Code (no GUI here); the same files are checked by the
headless tests above.
