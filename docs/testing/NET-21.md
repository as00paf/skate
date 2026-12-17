# NET-21: Manual test steps (the Netcode demo runs only near the camera)

The Feature Showcase **Netcode** station simulates a server and two clients in one process (`LoopbackPredictionComponent`).
That cost 1.0 ms per frame on the Pixel 8 Pro wherever the player was. Now the session runs only while the camera is
within the component's new **Active Radius** (default 25 m) of `[Netcode] Session`. Farther away the session stops.
Set the radius to 0 to run the demo at any distance (the old behavior).

**Prerequisite:** the editor and game must pass the active camera to `LoopbackPredictionSystem`. That one-line change
is in `Engine.kt`, which belongs to ECS, so it is filed as a NEEDS. Until it lands, the demo still runs at any distance,
as before.

Start the editor the way you usually do (IntelliJ `PAFSK8`). Use a **new project**, so it gets the current Showcase scene.

1. Open the `FeatureShowcase` scene, select `[Netcode] Session` and look at the **Netcode Test Bench** inspector.
   - A new row, **Active Radius**, reads 25. Hover the label: the tooltip says the session runs only within that many
     meters of the camera, and 0 runs it at any distance.
2. Press **Play** and click **Netcode** in the legend.
   - The camera moves to the station. The green, blue and orange boxes move along their path as before, and
     **Prediction Error** / **Interpolation Lag** update.
3. Click a station far from Netcode in the legend, for example the one at the opposite end of the Showcase.
   - Select `[Netcode] Session`: **Prediction Error** and **Interpolation Lag** read 0, because the session has stopped.
4. Click **Netcode** again.
   - The session restarts: the boxes start again from the beginning of the path, then move as in step 2.
5. Stop Play, set **Active Radius** to 0, press Play, and repeat step 3.
   - The readouts keep changing while the camera is far away: the demo runs at any distance.

Not run by the agent: the Pixel 8 Pro frame-time check. After the Engine wiring lands, capture the Android Showcase from
a station away from Netcode. `LoopbackPredictionSystem` should drop from about 1.0 ms to about 0 in the REN-110 CPU
cost table.
