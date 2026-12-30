# CLI-91: testing the AI kit warning when the engine kept its version

Build the CLI first: `gradlew.bat :tools:cli:installDist`. Run each command with
`tools\cli\build\install\skate\bin\skate.bat` (written `skate` below).

1. **Current kit.** Run `skate create Demo --dir C:\tmp\ai91 --ai-files`, then `skate validate C:\tmp\ai91\Demo`.
   Expected: no warning about AI files.
2. **Your own change.** Add a line at the end of `C:\tmp\ai91\Demo\AGENTS.md` and validate again.
   Expected: still no warning about AI files.
3. **Same version, other contents.** In `C:\tmp\ai91\Demo\.skate-ai-kit.json`, delete the line of
   `.claude/skills/skate-physics/SKILL.md`, and delete that file too: the project now looks written by a build whose
   kit did not have it. Leave `engineVersion` as it is. Validate again.
   Expected: a warning saying the AI files were written by another build of this engine version (1 outdated) and to
   run `skate ai update .`.
4. **Update.** Run `skate ai update C:\tmp\ai91\Demo`, then validate.
   Expected: `written` lists the skill file, `kept` lists `AGENTS.md`, and the warning is gone.

Covered headless by `AiKitUpdateTest` (the `StaleWarning_` tests).
