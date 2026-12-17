# ECS-59: Manual test steps (the engine passes the camera to the Netcode demo)

`Engine` now builds `LoopbackPredictionSystem` with the active camera's world position, so the Feature Showcase
**Netcode** demo stops when the camera is beyond its **Active Radius** (default 25 m) and restarts when it comes back.

Follow **docs/testing/NET-21.md**, steps 1 to 5, in the editor (IntelliJ `PAFSK8`, a new project so it has the current
Showcase scene). Step 3 is the one this task makes pass: with the camera at a far station, **Prediction Error** and
**Interpolation Lag** on `[Netcode] Session` read 0.

The agent ran the equivalent headless through the real engine wiring: `EngineLoopbackCameraTest` (camera at the
station: the demo runs; camera at the Lights station, beyond 25 m: the session stops and the readouts stay 0; back at
the station: it restarts; Active Radius 0: it runs at any distance).

Not run by the agent: the Pixel 8 Pro frame-time check in NET-21.md.
