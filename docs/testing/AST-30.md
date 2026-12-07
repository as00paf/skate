# AST-30: Linux and macOS exports

No scene content: this is an export target, tested by exporting any project (the skateboarding MainScene template
is a good one: it renders, has physics and plays sounds).

## Build the game jars

1. Start the editor the usual way (IntelliJ PAFSK8, or `gradlew run`); both build `gameJar`, which now writes three
   jars in `build/libs`: `skate-game.jar` (Windows), `skate-game-linux.jar` and `skate-game-macos.jar`.
   The first build downloads the Linux and macOS natives once.
2. Optional: `tools/scripts/verify-game-jar.sh` checks each platform jar holds its Bullet, Jolt and LWJGL natives and
   no Windows `.dll`.

## Export

1. Open a project, **File > Export Project**.
2. Under **Target**, pick **Linux build** (or **macOS build**). Leave the output folder empty.
3. Export. The build is in `<project>/builds/linux` (or `builds/macos`): `game.bin`, `manifest.json`,
   `game.settings.json`, `skate-game.jar` and `run-game.sh`. With "pack inside the jar" it is `<name>.jar` and
   `run-game.sh` only.

## Run (needs Java 17+ on that machine)

- Linux: copy the folder to a Linux PC, then `sh run-game.sh` (or `chmod +x run-game.sh` once, then `./run-game.sh`).
  Expected: the game window opens, the scene renders, the skater falls onto the ground and rides (physics), sound plays.
- macOS: copy the folder to a Mac, then `sh run-game.sh` in Terminal (it starts Java with `-XstartOnFirstThread`,
  which GLFW needs on macOS). Unsigned jars may need a right-click > Open the first time.

## Known limits

- **macOS rendering needs a REN change first:** the window asks for an OpenGL 3.3 context without the core-profile
  and forward-compatible hints, and macOS only gives 3.2+ contexts with them, so the window fails to open
  (reported as NEEDS REN).
- Jolt projects fall back to Bullet on Linux and macOS until the Jolt loader lists those platforms (reported to PHY).
- Linux x86-64 only (no ARM Linux natives in the jar).
