# TLG-86: Python audit (keep, port to Kotlin, or delete)

Status: **approved 2026-12-15** (decisions in §6; slices filed in §5). Author: skate-tooling. Context: docs/plans/phase-61.md step 1 (cleanup). Measured on
`agents/tooling` at `9279df1de` (master plus TLG-95/96) with `git ls-files '*.py'`, `wc -l` (physical lines) and
`git grep` for every file name outside the `.py` files themselves. No code changes in this task.

## 1. Summary

The repository has **18 Python files, 5,389 lines**. Python's 4,174 lines of herd tooling and tests make up most of
that. Every file has a job, and none of them runs inside the engine, the editor or the Gradle build. Python is a
JVM-side dependency in three places only, and in all three the file is a script that something outside the JVM runs:

- the editor copies `skate_export.py` / `skate_usd_to_gltf.py` to a temp file and hands it to the user's Blender,
- the editor copies `mediapipe_extract.py` and runs it with the user's Python (MediaPipe has no JVM binding),
- two Kotlin tests read Python files as text: `CommentRulesGuardTest` (regex drift check against `comment_rules.py`)
  and `AndroidTemplateBuildTest` (checks that `builder.py` maps `android template`).

Recommendation: **keep 15, delete 2 (one now, one after TLG-85), move 1; port none.** A port to Kotlin only
pays off when the code shares logic with the engine or runs often. None of these files does both: the Blender and
MediaPipe scripts must be Python. The herd tooling must run when the Gradle build is broken, and it must start in
milliseconds. The asset and fixture generators are run a few times a year against inputs outside the repo. A port
would rewrite about 1,200 lines of generators and 3,100 lines of builder for no change a user or agent would notice.

What does pay off is making the remaining Python easy to find and run: a short policy for when Python is allowed
(§4), one README for the asset generators, the stray `assets/` script moved next to the others, and `__pycache__/`
ignored (an untracked `builder.cpython-314.pyc` sits in this worktree today).

## 2. Inventory

Callers are the code, scripts and docs that name the file (`git grep`, excluding `.issues/` and the backlog archive).
"Manual" means a human or an agent runs it by hand, following the doc listed.

| # | File | Lines | Purpose | Callers | Recommendation |
|---|---|---:|---|---|---|
| 1 | `.github/workflows/shards/update_durations.py` | 33 | Builds `test-durations.tsv` (class, seconds) from CI JUnit XML zips, so the CI test shards balance by duration | Manual; docs/design/QA-38.md §refresh. No workflow runs it | **Keep** (QA) |
| 2 | `android/tools/make_vorbis_fixture.py` | 212 | Writes the minimal Ogg Vorbis fixture `noise-22050-stereo.ogg` for the Android decoder tests, without an encoder library | Manual; `AndroidAudioDecoderTest` KDoc, docs/android.md, docs/testing/AND-9.md | **Keep** (AND) |
| 3 | `assets/Textures/sources/generate_metal.py` | 30 | Procedural brushed-steel `assets/Textures/metal.png` (AST-10), Pillow | None: no doc or code names it | **Move** to `tools/scripts/metal_texture.py` and name it in `EngineDefaults` like the other generated assets (TLG) |
| 4 | `src/main/resources/blender/skate_export.py` | 102 | `.blend` to GLB export, run inside Blender (`bpy`) by the editor's Blender sync (AST-19) | `BlenderSync.kt` (resource), `BlenderImporterTest`, docs/design/AST-19.md | **Keep**: must be Python (AST) |
| 5 | `src/main/resources/blender/skate_usd_to_gltf.py` | 110 | USD to glTF conversion for the asset store, inside Blender (AST-16e) | `UsdConverter.kt` (resource), `UsdConverterTest` | **Keep**: must be Python (AST) |
| 6 | `src/main/resources/mocap/mediapipe_extract.py` | 266 | MediaPipe pose adapter for video mocap (ANI-17/18/20): check, probe, frames, extract; JSON lines on stdout | `MediaPipeBackend.kt` (resource), docs/mocap-setup.md | **Keep**: must be Python (ANI) |
| 7 | `src/test/resources/audio/make_mp3_fixtures.py` | 18 | Encodes the three MP3 test tones with LAME (`lameenc`) | Manual; `src/test/resources/audio/README.md` | **Keep** (AUD) |
| 8 | `tools/herdr/builder.py` | 1,786 | skate-builder: the herd's build queue (spool, lanes, retries, Android, run lane, results) | `build.sh`, `builder.sh`, `builder_test.py`, `AndroidTemplateBuildTest`, `build.gradle.kts` comment, tools/herdr/README.md, TLG-33 | **Keep** (TLG) |
| 9 | `tools/herdr/builder_test.py` | 1,305 | Offline tests of the builder against a fake Gradle, adb and run host | `builder.test.sh` | **Keep** (TLG) |
| 10 | `tools/herdr/comment_rules.py` | 45 | Rule 13 comment patterns and classifier | `hooks/pre-commit`, `comment-scan.sh`, `pre-commit.test.sh`, `CommentRulesGuardTest` (drift check) | **Keep** (TLG) |
| 11 | `tools/herdr/module-split.py` | 408 | TLG-61 module split: `plan`, `apply`, `check-branches`, `jar-diff` | Manual; TLG-61 (done), docs/testing/TLG-91.md (`jar-diff`), TLG-85 §6 (S3 branch check) and §9 (S5 jar diff) | **Delete after TLG-85 S5** (TLG) |
| 12 | `tools/herdr/module_split_test.py` | 197 | Offline tests of `module-split.py` on fixture trees | Manual (`python3 tools/herdr/module_split_test.py`) | **Delete with #11** (TLG) |
| 13 | `tools/scripts/foliage_models.py` | 210 | Generates the bundled CC0 foliage GLBs (two trees with LODs, a bush) with wind vertex colours (AST-65) | Manual; `EngineDefaults` KDoc, `assets/Models/Foliage/LICENSE.txt`, docs/testing/AST-65.md | **Keep** (AST) |
| 14 | `tools/scripts/quaternius_combat.py` | 33 | Builds `QuaterniusCombat.glb` from the Quaternius UAL1 export (ANI-57), using #15 | Manual; `CombatClips.kt` KDoc, THIRD_PARTY_NOTICES.md | **Keep** (ANI) |
| 15 | `tools/scripts/quaternius_parkour.py` | 249 | Builds `QuaterniusParkour.glb` from UAL1+UAL2: clip subset, Mixamo bone names, root motion folded into the hips (ANI-48) | Manual; #14, `ParkourClips.kt` KDoc, THIRD_PARTY_NOTICES.md, docs/testing/ANI-48.md, ANI-33 | **Keep** (ANI) |
| 16 | `tools/scripts/skate_jacket.py` | 128 | Cuts the placeholder skinned jacket `skate_jacket.glb` from the James body (GPL-28) | Manual; `EngineDefaults` KDoc, docs/testing/GPL-28.md | **Keep** (GPL) |
| 17 | `tools/scripts/split_james.py` | 217 | One-time split of `james.glb` into named body-part meshes (AST-66); refuses an already split file | Manual; docs/testing/AST-66.md only | **Delete** (AST) |
| 18 | `tools/scripts/tattoo_star.py` | 40 | Draws the bundled placeholder `tattoo_star.png` (GPL-28), Pillow | Manual; `EngineDefaults` KDoc, docs/testing/GPL-28.md | **Keep** (GPL) |
| | **Total** | **5,389** | | | keep 15, move 1 (counted in keep), delete 2 |

Groups by line count: herd tooling and its tests (#8 to #12) 3,741; editor-shipped adapters (#4 to #6) 478; asset
generators (#3, #13 to #18) 907; test fixture generators (#2, #7) 230; CI maintenance (#1) 33.

Outside the 18 files, Python also runs inline in shell scripts. These are in scope for the policy but not for
slices: `hooks/pre-commit` and `comment-scan.sh` (heredocs importing `comment_rules`), `discord-dm.sh` (JSON
parsing of the Discord API, four `python3 -c`), `verify-game-jar.sh` (zip listing when `unzip` is missing).
`herd.sh` requires `python3` at start. All of them are herd or CI shell, never the engine. They stay as they are:
replacing them with `jq` saves nothing (python3 is required anyway) and `discord-dm.sh` needs the URL and path
checks its Python does.

## 3. Reasons, by group

### 3.1 Must stay Python (#4, #5, #6)

The Blender scripts run inside Blender's embedded interpreter against `bpy`. There is no other language. The
MediaPipe adapter calls Google's Python package. MediaPipe ships Java only for Android, and the editor
deliberately leaves the model and its runtime to the user's own Python (docs/mocap-setup.md). All three are
resources the editor copies out and runs, they have Kotlin-side tests of the command lines, and their output formats
are documented. Nothing to change.

### 3.2 Herd tooling (#8 to #10)

`builder.py` runs Gradle (Windows `gradlew.bat` from WSL). A Kotlin builder would need a built jar to build the
jar. It also has to keep working when the Gradle build is red or its daemon is dead, which is exactly when the
builder matters. Every agent call (`build.sh status`, `wait`, `ping`) starts the process, and Python starts in tens
of milliseconds while a JVM takes about a second. It is stdlib only and covered by 1,305 lines of offline tests.
`herd.sh` already requires `python3`. Porting it would be a 3,100-line rewrite with a bootstrap problem and slower
calls. **Keep.** It is the largest file in the repository, though: if it keeps growing, splitting it into a package
(`builder/` with lanes, android, run, results) is the next step. That is a refactor, not part of this audit, and
needs no slice today.

`comment_rules.py` is loaded by the pre-commit hook on every commit in every worktree. A Kotlin hook would start a
JVM, which costs about a second per commit, and would depend on a built classpath. The regexes are duplicated in
`CommentRulesGuardTest`, but that test fails on any drift, so the duplication cannot go wrong silently. **Keep.**

### 3.3 One-time migration (#11, #12)

`module-split.py` did its job (TLG-61, archived). Its `plan` and `apply` rules are TLG-61's file placement and
serve no other move. Two of its subcommands are still in use:

- `jar-diff` measured TLG-91 and is the planned measure for TLG-85 S5 (the game jar without the editor);
- `check-branches` is the model for TLG-85 S3's branch check before the `game.*` package move.

**Delete after TLG-85 S5** rather than now. S3's own move script takes `check-branches` with it (that script is
TLG-85's to write: a package move with import rewrites, not a module move). After S5, `jar-diff` becomes a
`--diff BEFORE AFTER` option of `tools/scripts/verify-game-jar.sh`: about ten lines of `comm` on the two sorted entry
lists that script already reads. Then both Python files go.

### 3.4 Asset generators (#3, #13 to #18)

Each one documents how a committed binary asset was made: generated, CC0, or derived from a third-party file
under a recorded licence. That provenance is the reason to keep them, and THIRD_PARTY_NOTICES.md and the
`EngineDefaults` KDocs already point at them. They are run when a shape or a clip list changes, a few times a year,
and two of them need inputs that are not in the repo (the Quaternius zips). A Kotlin port would bring no new tests.
The way to test a generator is to run it again and compare the bytes, and that works in Python just as well. **Keep.**

The exceptions:

- **`split_james.py` (#17): delete.** It was a one-time edit of one file. It refuses an already split file, so it
  can never run on the committed asset again. Its only input is a blob in git history (`9377ecfb1`). Its output
  (`james.glb`) is committed, and `JamesBodyPartsTest` covers the body-part meshes it made. If a new default
  skater ever needs splitting, it will need a different joint table, and that belongs in the importer, not in this
  script. The script stays in git history. docs/testing/AST-66.md gets the commit that removed it, so the byte-for-byte
  reproduction stays possible.
- **`generate_metal.py` (#3): move.** It is the only script inside `assets/`, the engine content folder that
  projects and packs read from, and nothing names it. It moves to `tools/scripts/metal_texture.py` with the
  standard header (purpose, usage line, dependencies), and the `EngineDefaults` entry for `metal.png` names it.

### 3.5 Fixture generators (#2, #7) and CI (#1)

Same reasoning as the asset generators: they record how a committed binary fixture was made, they are run by hand
and rarely, and their owners' docs show how. `make_vorbis_fixture.py` writes Vorbis by hand because no encoder
library is used. A Kotlin copy would be 200 more lines with nothing new to test. `make_mp3_fixtures.py` needs LAME,
and the JVM build has no LAME encoder. `update_durations.py` reads CI artifact zips on a developer's machine. As a
Gradle task, it would only add configuration time to every build. **Keep all three.**

## 4. Proposed policy (for GameEngine.md, lead's file)

> Python is allowed only (a) inside third-party tools that require it (Blender, MediaPipe), shipped as editor
> resources the editor runs, (b) for herd and CI tooling that must run outside Gradle (`tools/herdr`,
> `.github/workflows`), and (c) for offline generators of committed assets and test fixtures, under `tools/scripts/`
> or next to the fixture's README. These must be stdlib only when possible, and must have a docstring with purpose,
> usage line and dependencies. The asset or fixture they make must name them. Everything the engine, the editor,
> the CLI/MCP or the Gradle build runs is Kotlin.

Today every file already meets (a), (b) or (c), except `generate_metal.py`, which is not under `tools/scripts/` and
not named by its asset (slice P1).

## 5. Proposed slices

| Slice | Owner | What | Size | Depends on | Task |
|---|---|---|---|---|---|
| P1 | TLG | Move `assets/Textures/sources/generate_metal.py` to `tools/scripts/metal_texture.py` with the standard header; add `__pycache__/` to `.gitignore`; write `tools/scripts/README.md`: one row per generator (output, inputs, dependencies, command line) | S | none | TLG-97 |
| P2 | AST | Name the moved script in the `EngineDefaults` KDoc for `metal.png` (the file is AST's, P1 does not touch it) | XS | P1 | AST-85 |
| P3 | AST | Delete `tools/scripts/split_james.py`; docs/testing/AST-66.md points at the removing commit for reproduction | XS | approval of §3.4 | AST-85 |
| P4 | TLG | After TLG-85 S5: add `--diff BEFORE AFTER` to `verify-game-jar.sh`, delete `module-split.py` and `module_split_test.py`, update docs/testing/TLG-91.md's command | S | TLG-85 S5 | TLG-97 |
| P5 | lead | Add the §4 policy to GameEngine.md (or the copilot instructions) | XS | approval of §4 | done (GameEngine.md rule 16) |

A guard that new Python lands only where rule 16 allows is QA-55 (QA).

No port slices. If the human prefers a single language for generators anyway (Q1 option B), the port would be one
TLG slice per group (glTF generators #13 to #17, images #3 and #18, fixtures #2 and #7), each verified by
regenerating its committed files byte for byte before the Python file is deleted.

## 6. Decisions (2026-12-15)

- Q1: **A**, port nothing (the human).
- Q2: **A**, delete `split_james.py` (the lead; AST-85).
- Q3: **A**, the §4 policy is GameEngine.md rule 16, with a pointer in `.github/copilot-instructions.md` (the lead, on
  master).

The questions as asked:

1. **Ports.** A (recommended): port nothing; Python stays for Blender/MediaPipe, herd tooling and offline
   generators, under the §4 policy. B: port the asset and fixture generators (#2, #3, #7, #13 to #18, about 1,140
   lines) to Kotlin tools so the repository has one language outside Blender, MediaPipe and the herd. B costs three
   slices, and `make_mp3_fixtures.py` would need a JVM MP3 encoder dependency or would have to stay Python anyway.
2. **`split_james.py`.** A (recommended): delete it; it can only run on a file from git history and its output is
   committed. B: keep it as provenance next to the other generators.
3. **Policy.** A (recommended): add §4 to GameEngine.md so new Python lands only in the allowed places. B: no
   written rule; reviews catch it.
