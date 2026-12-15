# TLG-97: tools/scripts README, metal_texture.py, verify-game-jar.sh --diff (TLG-86 P1 and P4)

What changed:

- `assets/Textures/sources/generate_metal.py` moved to `tools/scripts/metal_texture.py`, with a header giving its
  purpose, usage line and dependencies. The drawing code is unchanged. No `.py` file is left under `assets/`.
- `tools/scripts/README.md` lists every generator: output, inputs, dependencies and command line.
- `.gitignore` ignores `__pycache__/`.
- `tools/scripts/verify-game-jar.sh --diff BEFORE AFTER` compares two jars without building. It prints the removed
  and added entries, the counts per folder, then the entries and the sizes before and after. It replaces
  `tools/herdr/module-split.py jar-diff`, and `module-split.py` and `module_split_test.py` are deleted.

## Steps

1. `git ls-files 'assets/**.py'` (WSL, Git Bash or PowerShell with git).
   - Expected: no output.
2. `python3 -I tools/scripts/metal_texture.py /tmp/metal.png`, then `cmp /tmp/metal.png assets/Textures/metal.png`
   (needs Pillow).
   - Expected: `cmp` prints nothing: the bytes match with Pillow 12.1.1. Another Pillow version may encode the PNG
     differently. The image is still the same brushed steel: 1024 x 1024, tileable.
3. Open `tools/scripts/README.md`.
   - Expected: a row for every script in `tools/scripts/`: the seven Python generators (`foliage_models.py`,
     `metal_texture.py`, `tattoo_star.py`, `skate_jacket.py`, `split_james.py`, `quaternius_parkour.py`,
     `quaternius_combat.py`), the two `mixamo_*.sh` and `verify-game-jar.sh`.
4. Keep a copy of a game jar from before a change, build again, then
   `tools/scripts/verify-game-jar.sh --diff <copy> build/libs/skate-game.jar`.
   - Expected: `-` lines for removed entries, `+` lines for added ones, the counts per folder, then four total lines
     (`entries`, `uncompressed`, `on disk`, `N removed, M added`). Exit code 0. Two identical jars give
     `0 removed, 0 added` and no entry lines.

## Run by the agent

- `tools/scripts/verify-game-jar.test.sh` (offline, fixture jars): every case passes.
- Step 2: the generated `metal.png` matches the committed one byte for byte (Pillow 12.1.1).
- Step 4 on the TLG-91 jars (the 2026-12-14 jar against this branch's `build/libs/skate-game.jar`): the entry lists
  match `module-split.py jar-diff` line for line (checked before it was deleted). The totals are those in
  docs/testing/TLG-91.md: 62763 -> 59201 entries, 392.9 -> 368.2 MB uncompressed, 154 -> 144 MB on disk, 3575
  removed, 13 added.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.architecture.*"`.
- Not run: `verify-game-jar.sh` without `--diff`. It runs Gradle directly and is unchanged apart from where
  `list_jar` is defined.
