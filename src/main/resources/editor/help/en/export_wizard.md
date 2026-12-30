# Export Project

Export Project builds a copy of your game that other people can play without the editor. This is the step between "it works on my machine" and "send it to a friend".

## What it is

Exporting collects the scenes and assets your game needs, packs them into one file (`game.bin` with a `manifest.json`) and, for a Windows build, adds the game program as a `.exe` named after your project. The `.exe` has the project icon and carries its own Java, so players do not need to install anything. The result goes in an output folder you choose.

There are five targets:

- **Windows build**: a complete game folder you can zip and share. It needs the game program (the **game jar**). If the window cannot find it, run `gradlew gameJar` in the engine's source folder or choose a jar yourself.
- **Linux build**: the game program for Linux and `run-game.sh`, which starts it. Players need Java 17 or later.
- **macOS build**: the same for macOS (Intel and Apple silicon). Players need Java 17 or later.
- **Android**: an APK to install on a device, or an App Bundle for Google Play. It needs the Android SDK and the engine's Android player template; the package id and the signing keystore are in [Project Settings](project_settings.md) > **Android**.
- **Asset pack only**: only `game.bin` and `manifest.json`, for an existing game program.

## How to use it

1. Save your work and choose **File > Export Project**, or click the **Export** button at the top right of the editor, left of the Settings gear.
2. Choose the **Target**.
3. Tick the **Scenes** to include. The startup scene is always included.
4. Set the options:
   - **Compress assets** makes the build smaller but a little slower to load.
   - **Only referenced assets** leaves out files no scene, prefab or setting uses.
   - **Include video export** (Windows, Linux and macOS) ships the FFmpeg program and its licence, so players save replays as MP4 videos. Without it their videos are large `.avi` files. If the editor finds no FFmpeg build, the export says where it looked.
5. Choose the **Output folder**, or click **Default**. Do not choose the project folder itself.
6. Click **Export** and wait while the steps run: saving, collecting, packing, verifying and copying. **Cancel** (or Esc) stops the export; an earlier export in the same folder keeps working.
7. When it is done, click **Open Folder** to see the result. Double-click the `.exe` to play. A Debug build also has `run-debug.bat`, which keeps the console open if the game crashes.

The `.exe` is built with `jpackage`, which comes with a JDK 17 or later. If the editor runs on a Java without it, set `JAVA_HOME` to a JDK: until then the export warns and writes `run-game.bat` instead, which needs Java installed on the player's machine.

The game starts with the graphics backend chosen in [Project Settings](project_settings.md). Vulkan is experimental: test the exported game before you share it.

If the export fails, the window explains why and what to do. **Back to Options** lets you change a setting and try again.

## Related windows

- [Project Settings](project_settings.md): startup scene, graphics backend and quality.
- [Shell](shell.md): check or pack the project with the Skate CLI.
- [Console](console.md): details of a failed export.
