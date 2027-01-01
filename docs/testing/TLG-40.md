# TLG-40: `skate pack --stats`, how to test

`skate pack <project> --stats` packs the project into `Builds/game.bin` as before, then prints what the pack index
(the JSON atlas at the head of `game.bin`) costs to load (AST-18 §2, AST-32):

- its entry count;
- the atlas size and the pack size;
- the first (cold) decode time and the median of 20 more (warm), decoded the way the game reads it.

Only the index header is read, not the packed files. Without `--stats`, `skate pack` is unchanged.

1. Generate a sample: `.\gradlew.bat :tools:cli:run --args="sample falling-blocks --dir build\manual-test"`.
2. Pack it with stats: `.\gradlew.bat :tools:cli:run --args="pack build\manual-test\FallingBlocks --stats"`.
   - Expected: `Packed assets into …\Builds\game.bin (N bytes)`, then two lines like
     `pack index: 41 entries, 3.2 KB atlas in a 812.4 KB pack` and
     `atlas decode: cold 25.13 ms, warm median 0.41 ms`. The numbers vary with the project and the machine. The
     cold decode is usually slower than the warm one (class loading and JIT warm-up). The pack size matches N.
3. `.\gradlew.bat :tools:cli:run --args="help"`.
   - Expected: the `pack <project> [--stats]` line describes the option.
4. `.\gradlew.bat :tools:cli:run --args="pack --stats"`.
   - Expected: `skate: 'pack' expects exactly one <project> argument`, then the usage, with exit code 2.

Automated: `.\gradlew.bat :tools:cli:test`:
- `CliArgumentsTest.CliArguments_PackTakesAStatsFlag`;
- `SkateCliServiceTest.CliService_PackStats_PrintsTheIndexStatsOfAPackedSample`, which packs the Falling Blocks sample,
  checks the entries, sizes and printed text, and runs `skate pack <project> --stats` end to end.
