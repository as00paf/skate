# NET-18: Manual test steps (Steam found through ServiceLoader)

The runtime no longer names Steam. `PlatformServicesFactory` asks the first `PlatformServicesProvider` registered in `META-INF/services/com.pafoid.skate.engine.platform.PlatformServicesProvider`. The desktop registers `SteamPlatformServicesProvider`. With no provider registered (Android later), the game runs on the no-op fallback and says "Steam not supported on this platform". On desktop nothing should look different from NET-13.

## 1. Steam on, Steam client running (needs Steam)

1. Start the Steam client and log in. In Project Settings › Steam, tick **Use Steam**, set **App ID** to `480` (Valve's Spacewar test app), click **OK**.
2. Press **Play**.
   - No "Play runs without Steam" line in the Console. Your Steam friends list shows you as playing **Spacewar**.
   - The Console must **not** say "Steam not supported on this platform". If it does, the provider registration is missing from the classpath.
3. Close the editor: within a few seconds Steam no longer shows you in game.

## 2. Steam on, Steam client closed

1. Close the Steam client, keep the settings from step 1, press **Play**.
   - The Console shows "Play runs without Steam: Steam not available" (or "Steam failed: …" when the Steamworks natives are missing), as before NET-18.

## 3. Exported game (optional)

1. With Use Steam on and App ID `480`, export the project (File › Export) and run the exported game with the Steam client open.
   - Steam shows you playing Spacewar until you close the game window. The registration ships in the same jar as the other desktop services (audio device, image decoders).

## 4. Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.platform.*" --tests "com.pafoid.skate.architecture.*"
```

- `PlatformServicesProviderTest`:
  - The test classpath registers `SteamPlatformServicesProvider`. Finding the provider does not start Steam.
  - No registration, or one that names a missing class, gives no provider. It does not throw.
  - The factory with no provider falls back with "Steam not supported on this platform" and does not write `steam_appid.txt`.
- `PlatformServicesTest` and `PlatformRuntimeTest` are unchanged and still pass.
