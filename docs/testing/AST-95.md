# AST-95: Export writes no .meta beside docs/ or game.settings.json

CB-3 found that an export left `.meta` sidecars in the project, beside `docs/*.md` and the root `game.settings.json`.
The export scans the project (`AssetRegistry.scan`, via the packer), and the scan gave every file it walked a sidecar.

Now the scan and the packer skip, at the project root only:
- the `docs/` folder (any case), like `Scenarios/` (AST-94): nothing in it gets a `.meta` or is packed;
- `game.settings.json`: no `.meta`, never packed (the exporter writes its own `game.settings.json` from the project).

Already skipped before: root `*.md`, `*.markdown`, `*.txt`, `*.jsonl`, `*.log`, files without an extension, the
`.skateproject`. A `docs/` folder or a `game.settings.json` deeper down (`Assets/docs/poster.png`) is still content,
and a `.md` below the root is still registered (unchanged).

Covered headlessly by `NonAssetFilesExportTest`: a real export (`ProjectExporter.export`) of a project with `docs/`,
`game.settings.json`, `GAME.md` and `batch.jsonl` leaves `.meta` only beside the three real assets, and packs none of
those files; plus the scan, the full pack and the rules on their own.

## Steps

1. In a project under git (for example a copy of a sample), with a clean `git status`, add `docs/design.md`,
   `docs/shots/hud.png` and, if it is missing, a `game.settings.json` at the project root (`{}`). Commit them.
2. Open the project in the editor and export it (*File > Export Project*).
3. Expected: `git status` shows no new `.meta` file (`docs/design.md.meta`, `docs/shots/hud.png.meta` and
   `game.settings.json.meta` do not exist). Only the build output changes.
