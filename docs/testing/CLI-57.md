# CLI-57: skate cache stats / clear

What changed: `skate cache stats <project>` and `skate cache clear <project>` report and delete the project's
import cache, `.skate/cache/import` (docs/design/AST-100.md). They are aliases of the operations `cache.stats`
and `cache.clear`, also MCP tools `cache_stats` and `cache_clear`.

1. Open a terminal with `skate` on the PATH (an install's `bin` folder, see docs/cli.md).
2. `skate sample --dir <folder>` to make a Feature Showcase project, or use any project you have.
3. `skate cache stats <folder>/FeatureShowcase`. Expected: one JSON object with `path` ending in
   `.skate/cache/import`, `exists`, `entries`, `bytes`, `maxBytes` (2147483648) and `kinds` (one object per
   kind, such as `texture` and `font`, each with `entries` and `bytes`). Before anything was cooked: `entries` 0,
   `exists` false.
4. Open the project in the editor once (cooks its imports into the cache when the import cache slices are in),
   close it, run step 3 again. Expected: `entries` and `bytes` above 0.
5. `skate cache clear <folder>/FeatureShowcase`. Expected: `deletedEntries` and `deletedBytes` match step 4, and
   the `.skate/cache/import` folder is gone. Run step 3: `entries` 0.
6. `skate cache --help` and `skate cache clear --help` print the command's usage. `skate cache trim x` exits 2 with
   "Unknown 'cache' subcommand".

Hit counts are not reported: they live only in the editor session that cooks.
