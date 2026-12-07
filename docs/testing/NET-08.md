# NET-08 / NET-10: Manual test steps (network settings and components in the editor)

Networking setup is now editable in the editor. **Project Settings › Network** edits the project's `NetConfig`, which is saved in the `.skateproject` file. Network Identity, Network State and Netcode Test Bench now appear in **Add Component**. Real multiplayer (UDP or Steam players) is not wired into the game yet, so these steps use the Feature Showcase **Netcode** demo. That demo runs a server and two clients in-process with the project's network settings.

Start the editor the way you usually do (IntelliJ `PAFSK8`, or `.\gradlew.bat run` on Windows). Create a **new project** so it gets the current default scenes.

## 1. Project Settings › Network

1. Open **Settings › Project Settings...** and pick **Network** in the category list. Typing `network` or `tick` in the search box also finds it.
   - You should see two groups. **Timing** has Tick rate (60), Snapshot rate (20 per second) and Interpolation delay (100 ms). **Players and prediction** has Max players (16), Lag compensation (250 ms), Input redundancy (3) and Max prediction (3000 ms).
   - Below them, a grey summary reads: "A snapshot every 3 ticks, interpolation 6.0 ticks behind, up to 180 inputs kept for replay."
   - At the bottom, **Protocol version** (2) is read-only. Every row has a help tooltip on its label.
2. Open the **Snapshot rate** list. It offers only the divisors of 60 (1, 2, 3, 4, 5, 6, 10, 12, 15, 20, 30, 60 per second).
3. Drag **Tick rate** to 50 and release. Snapshot rate moves to **10 per second**, the nearest divisor at or below 20, and the summary updates.
4. Press **Ctrl+Z**. Tick rate goes back to 60 and Snapshot rate to 20. The **Command History** window (a Debug window, docked at the bottom by default) lists "Set Network Settings".
5. Set **Max players** to 4, then click the **↺** button on that row. It returns to 16. Change two or three values, then click **Reset to defaults**: every row returns to the values in step 1, as one undoable change.
6. Set **Interpolation delay** to 400 and **Max players** to 8, then click **OK** (it saves the project). Close the project and reopen it from the start screen. Open Project Settings › Network again: the values are still 400 and 8.
7. (NET-10) Below them, the **Connection** group has **Transport** (Automatic (Steam, else UDP)), **Port** (27015) and **Lobby visibility** (Friends only). Hover each Transport choice for its tooltip.
   - Type `80` in **Port** and press Enter: it becomes **1024** (unprivileged ports only). Type `40000`: it stays. Ctrl+Z restores 1024, then 27015.
   - Set **Transport** to **Direct UDP**: **Lobby visibility** greys out and its help says lobbies are off. Set it back to Automatic: the list is enabled again.
   - Set **Lobby visibility** to **Public**, Transport to Direct UDP and Port to 40000, click **OK**, close and reopen the project: the three values are kept.

## 2. The Netcode demo uses the settings

1. Keep Interpolation delay at **100**. Open the `FeatureShowcase` scene tab, press **Play** and click **Netcode** in the legend.
   - The blue box (own prediction) stays on the green ghost (server). The orange box (another client) trails behind.
2. Select `[Netcode] Session` in the hierarchy and note **Interpolation Lag (m)**.
3. Still in Play, open Project Settings › Network and set **Interpolation delay** to **400**.
   - The session restarts: the boxes jump back to the start of the path for a moment.
   - After that, the orange box trails clearly further behind the green ghost than before, and **Interpolation Lag** is larger.
4. Set **Tick rate** to 30. The rider still moves at the same speed in real time, because the demo runs as many network ticks as the frame time covers. Stop Play, then use Reset to defaults (or Ctrl+Z) to restore the settings.

## 3. Network components in the inspector

1. Select `[Netcode] Replicated Object` in the `FeatureShowcase` scene (it has no mesh, so pick it in the hierarchy).
   - **Network Identity**: **Prefab Id** reads `player` and is editable. Network Id and Owner Client show `0`, read-only, with a "Live value (read-only)" tooltip.
   - **Network State**: **Replicated Values** shows `0, 0, 0, 0, 0, 0, 0, 0`, read-only. In a narrow Properties panel the values wrap onto a second line; the panel does not get a horizontal scrollbar.
2. Select any other object and click **Add Component**. Type `network`: **Network Identity** and **Network State** are listed. Type `netcode`: **Netcode Test Bench** is listed. Add Network Identity and set its Prefab Id. Ctrl+Z removes the component again.
3. Switch the editor language to French (Editor Settings). The category reads **Réseau**, and the components read **Identité réseau**, **État réseau** and **Banc d'essai réseau**.

## 4. Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.net.*" --tests "com.pafoid.skate.editor.commands.project.NetworkSettingsTest" --tests "com.pafoid.skate.editor.systems.ProjectManagerCreateTest" --tests "com.pafoid.skate.game.samples.*"
```

- `NetConfigEditsTest`:
  - Snapshot rates are the tick rate's divisors.
  - A tick rate change snaps the snapshot rate; every edit is clamped to its range.
  - `NetConfig` round-trips without `protocolVersion`.
  - New servers and clients use `NetSettings`.
  - The three components are addable `ComponentType`s.
- `NetworkSettingsTest`:
  - The command applies to the project and `NetSettings`, and undo restores both.
  - The project file keeps the settings.
  - Every panel row gives a valid config, and ↺ restores the default.
- `LobbySessionTest` (NET-10):
  - `host()` uses the project's max players, lobby visibility and port; `joinDirect` uses its port.
  - Direct UDP ignores Steam: no lobby is created and `join` fails with "lobbies off".
  - New sessions default to `NetSettings`.
- `NetConfigEditsTest` (NET-10): the port is clamped to 1024..65535; transport, port and visibility round-trip, and older project files get the defaults.
- `ProjectManagerCreateTest.ProjectManager_SaveOpenAndClose_KeepAndApplyTheNetworkSettings`: open applies the project's settings, and close resets them.
- `LoopbackPredictionSystemTest`:
  - A settings change restarts the demo session with the new values.
  - `advance` keeps real time at 30, 60 and 120 Hz.
- `ShowcaseCoverageTest` loads the real Feature Showcase scene and finds the new components in it.
