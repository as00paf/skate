# CLI-8: testing `skate ai update`, `skate ops --grep` and the old-kit warning

Build the CLI first: `gradlew.bat :tools:cli:installDist`. Run each command from the repository root with
`tools\cli\build\install\skate\bin\skate.bat` (written `skate` below). Use a scratch folder such as `C:\tmp\ai`.

1. **Search for operations.** Run `skate ops --grep rigid body`.
   Expected: only operations with both words in the id, description or options are listed, each with its options.
   `skate ops --grep update ai files` lists `project.updateAiFiles` first. `skate ops --grep zzz` prints
   "no operation matches" and exits with code 1.
2. **Create a project with AI files.** Run `skate create Demo --dir C:\tmp\ai --ai-files`, then
   `skate validate C:\tmp\ai\Demo`. Expected: "Project is valid" and no warning about AI files.
3. **Make the kit look old.** Open `C:\tmp\ai\Demo\.skate-ai-kit.json` and change `engineVersion` to `"v0.0.1"`. Add
   a line `My notes` at the end of `C:\tmp\ai\Demo\AGENTS.md`. Run `skate validate C:\tmp\ai\Demo`.
   Expected: a warning saying the AI files were written by engine v0.0.1 and to run `skate ai update .`.
4. **Update.** Run `skate ai update C:\tmp\ai\Demo`. Expected JSON: `previousEngineVersion` is `v0.0.1`, `kept` is
   `["AGENTS.md"]`, `newFiles` is `["AGENTS.md.new"]`. `AGENTS.md` still ends with `My notes`; `AGENTS.md.new` is the
   current kit's hub (it mentions `skate ops --grep` and `skate ai update`). Validate again: no AI files warning.
5. **Force.** Run `skate ai update C:\tmp\ai\Demo --force`. Expected: `written` is `["AGENTS.md"]`, `My notes` is
   gone and `AGENTS.md.new` is deleted.
6. **MCP.** In an MCP client connected to `skate-mcp`, call `operations_search` with `{"query": "export android"}`.
   Expected: `project.export` and the Android operations, each with `tool`, `kind` and `options`.

Steps 1 to 5 are covered by `AiUpdateCliTest` (tools:cli) and `AiKitUpdateTest`; step 6 by `OperationSearchTest`
on the operation itself (the MCP server lists every operation as a tool).
