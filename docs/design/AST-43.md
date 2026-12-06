# AST-43: single-jar game packaging

Status: approved by the human 2026-12-05 with changes (see Decisions); implemented.

## Goal

The human (Discord 2026-11-17) asked for an export that ships as **one file**: the game code, `game.bin` and everything
else inside the game jar. The separate-file layout stays where it helps patching or streaming (AST-40).

Done when: an export option produces a single runnable jar (`java -jar <Game>.jar`, or a double-click with Java
installed), with tests.

## Today

| Target | Output folder |
|---|---|
| `WINDOWS` | `<name>.exe`, `app/skate-game.jar`, `runtime/` (jpackage, AST-31), `game.bin`, `manifest.json`, `game.settings.json`, `CREDITS.txt` (falls back to `skate-game.jar` + `run-game.bat` when jpackage is missing) |
| `PACK_ONLY` | `game.bin`, `manifest.json`, `game.settings.json`, `CREDITS.txt` |

At startup the game finds `game.bin` with `GameBin.candidates()`: `-Dskate.bin`, then the jar's folder, then the
working directory. Since AST-40 it reads the pack through `FileChannelPackSource` (positional reads, never the whole
file), and streamed terrain chunks rely on that.

`skate-game.jar` is about 148 MB with 60,012 entries (`gradlew gameJar`, dependency entries copied without
recompressing).

## Design

### 1. The option: "Pack data inside the game file"

A checkbox on the Windows target, `ExportOptions.embedPack` (remembered per project). It applies to both launchers
of that target, now an explicit choice, `ExportOptions.launcher`:

| Launcher | `embedPack` off (today) | `embedPack` on |
|---|---|---|
| `EXE` (jpackage, AST-31) | `<name>.exe`, `app/`, `runtime/`, `game.bin`, `manifest.json`, `game.settings.json`, `CREDITS.txt` | `<name>.exe`, `app/` (its `skate-game.jar` holds the pack), `runtime/` |
| `JAR` (needs Java 17+) | `skate-game.jar`, `run-game.bat` + the loose pack files | **`<name>.jar` only** (plus `run-debug.bat` in Debug) |

`EXE` without a JDK `jpackage` falls back to `JAR`, as before (warning `LAUNCHER_NO_JPACKAGE`).
`PACK_ONLY` ignores the checkbox. The separate pack (`embedPack` off) is still the right choice for patching: a
data-only update replaces `game.bin` (`PACK_ONLY`) without touching the 148 MB jar.

### 2. Jar layout

The game jar (`<name>.jar`, or `app/skate-game.jar` for the exe) is `skate-game.jar` plus these entries under
`skate-pack/`:

| Entry | Method | Content |
|---|---|---|
| `skate-pack/game.bin` | **STORED** | the pack, unchanged (atlas header + entries; each entry already gzipped when `compress`) |
| `skate-pack/manifest.json` | deflated | checksums (`PackManifest`) |
| `skate-pack/game.settings.json` | deflated | the export's settings defaults (backend, quality, language, ...) |
| `skate-pack/CREDITS.txt` | deflated | the credits (only when something packed needs credit) |
| `skate-pack/index.json` | deflated | `{ schema: 1, binOffset, binLength, debug }` |

`game.bin` is **stored**, not deflated, so its bytes sit unchanged in one contiguous range of the jar file.
`binOffset` is where that range starts, so the game reads the pack through the same `FileChannelPackSource` with a
base offset: streaming (AST-40) works the same in both layouts, and nothing is extracted to disk.

### 3. Writing the jar: append, never recompress

A new engine utility, `JarAppender` (`engine/utils`), uses only the JDK:

1. Reads the end of central directory (EOCD, plus the ZIP64 EOCD when present) of `skate-game.jar`.
2. Copies the jar's bytes up to its central directory unchanged (a file copy, under a second for 148 MB).
3. Writes the new local entries. For `game.bin` it streams the file once to get its CRC-32, then writes the header
   and copies the data; the offset of the data is known at that point and goes into `index.json`, which is written
   last.
4. Writes the old central directory bytes unchanged, then the new records, then a new EOCD: ZIP64 when the
   entries exceed 65,535 (we are at 60,016) or an offset exceeds 4 GB.

Rewriting the jar with `ZipOutputStream` would recompress 378 MB of classes and natives (about 20 s, like a cold
`gameJar`). The project's only raw-copy zip library (commons-compress) is on the Gradle buildscript classpath, not
on the runtime classpath.

The pack itself is built in `<output>/.skate-jar/` and that work folder is deleted afterwards. Files from an
earlier export of another target (`game.bin`, `manifest.json`, `run-game.bat`, `skate-game.jar`, the jpackage
exe/`app/`/`runtime/` through `JPackageLauncher.removeLauncher`) are removed, so the folder holds one obvious thing
to run. The other targets remove a stale `<name>.jar` the same way.

Verification (the existing `VERIFYING` step): open the result with `java.util.zip.ZipFile`, check that
`skate-pack/game.bin` is STORED and that its length matches, then run `PackBuilder.verify` on the pack read
through the recorded offset. This checks that the jar loads and that the offset is right.

### 4. Running: `GameBin`

`GameBin.read` looks in this order:

1. `-Dskate.bin=<path>` (unchanged: an explicit override wins).
2. **New:** the running jar's own `skate-pack/index.json` (a class-loader resource). When present, `Pack` wraps
   `FileChannelPackSource(jar, baseOffset = binOffset, length = binLength)`; a first check reads the local header
   at the offset and confirms the entry name.
3. The jar's folder, then the working directory (unchanged).

`FileChannelPackSource` gets an optional `baseOffset` and `length` (defaults keep today's behavior).
`GameBin.Pack.file` becomes the jar for an embedded pack, so settings and logs go next to it.

**Settings:** `game.settings.json` is written by the game (locale, backend choice, options). A jar cannot be written
while it runs, so player choices go to `game.settings.json` **next to the jar**, created on the first change. When
that file is missing, the game reads the defaults from `skate-pack/game.settings.json` (new
`GameSettingsStore(file, logger, defaults)`). The first start of a single-jar build writes nothing until the player
changes something.

**Debug builds:** a jar cannot carry `-Dskate.debug=true`. `index.json` holds `debug: true` for a Debug export, and
the game sets the property at startup when it is not already set. Debug exports also write `run-debug.bat`
(`java -jar` + pause on error), as the exe target does.

### 5. Editor

`ExportWizardWindow` gets, under the Windows target: a Launcher row (`EXE` / `JAR` radios) and the checkbox
"Pack data inside the game file". `ExportWizard` and `ExportPreferences` carry both. Strings (EN + FR) go in
`editor/strings/assets.properties`. The window change is EDT's file, made under rule 1 and listed for EDT review.

### 6. Out of scope

- Signing the jar, or Linux/macOS launchers.
- Removing `PACK_ONLY` or the separate layout.

## Tests (unit, no integration)

- `JarAppenderTest`: appending to a small jar gives a jar `JarFile` opens with the old and new entries readable,
  `Main-Class` kept and `game.bin` STORED at the recorded offset; a source jar of 70,000 entries gives a ZIP64 EOCD
  that `ZipFile` reads; a source jar that already has a ZIP64 EOCD; an entry name already in the jar is refused.
- `FileChannelPackSourceTest`: base offset and length, and reads past the window fail.
- `GameBinTest`: an embedded index wins over a `game.bin` in the jar's folder; `-Dskate.bin` still wins over the
  embedded index; a wrong offset (bad local header) fails loudly.
- `ProjectExporterTest`: jar launcher + `embedPack` with a fake game jar writes exactly `<name>.jar`; leftover
  `game.bin`/`run-game.bat` from a `WINDOWS` export are removed; verification fails on a corrupt index; Debug writes
  `debug: true` and `run-debug.bat`.
- `GameSettingsStoreTest`: packed defaults apply when no file exists; the first `update` writes the file next to
  the jar.
- `ExportWizardTest`: `embedPack` and the launcher reach `ExportOptions` and are remembered per project.

Manual test (`docs/testing/AST-43.md`): export the default project with launcher **Jar** and **Pack data inside the game file**, copy only the
`.jar` to an empty folder, double-click it (or `java -jar`), walk to the streamed terrain area, change the language
in the pause menu, restart, and check that the language is kept (`game.settings.json` now next to the jar).

Files: about 12 (3 engine, 1 game, 1 editor + strings, 6 tests, 1 testing doc).

## Decisions (human, 2026-12-05)

1. Single-jar player settings: `game.settings.json` **next to the jar** (for the exe: next to the exe, through
   `-Dskate.home=$APPDIR\..`), created on the first change; defaults come from inside the jar.
2. **Changed:** no new target; a checkbox "Pack data inside the game file" that also applies to the exe.
   *Assumption (skate-assets, for the lead to confirm):* with only a checkbox, an editor running on a JDK always
   builds an exe, so a single jar could never be produced. The Windows target therefore gets an explicit launcher
   choice (exe / jar); the jar launcher already existed as the no-jpackage fallback. Checkbox + jar launcher = one
   `<name>.jar`.
3. **Changed:** `CREDITS.txt` lives **inside the jar only** when the pack is embedded (a loose one from an earlier
   export is removed).
4. skate-assets makes the `ExportWizardWindow` change and lists it for EDT review.

## Questions asked (answered above)


1. **Where single-jar player settings are saved.** (a) *Recommended:* `game.settings.json` next to the jar,
   created on the first change, as the other targets do today. (b) A per-user folder
   (`%APPDATA%/<game name>/`), which works when the jar sits in a read-only folder but differs from the exe
   target.
2. **How the option appears in the export wizard.** (a) *Recommended:* a third target, "Single jar (needs Java)",
   next to "Windows" and "Pack only". (b) A checkbox "Pack data inside the game file" that also applies to the
   exe target (the exe folder would still be multi-file).
3. **Credits for OSM-based content (ODbL).** (a) *Recommended:* `CREDITS.txt` inside the jar *and* written next
   to it (the jar alone is still a complete game; the loose file is there to read). (b) Inside the jar only.
4. **Who changes the wizard's game-jar section.** (a) *Recommended:* skate-assets makes the one-line change in
   `ExportWizardWindow` and lists it for EDT review. (b) An EDT follow-up task.
