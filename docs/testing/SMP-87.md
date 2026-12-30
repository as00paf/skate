# SMP-87: Feature Showcase, a tilted snow mesh that takes trails

Only new Feature Showcase projects get this.

1. **File > New Project**, template **Feature Showcase**. Open the `FeatureShowcase` scene and press **Play**.
2. In *Demo areas*, click **+ Physics**, then **Surfaces**. Look at the left end of the pad: two tilted snow boxes stand in front of
   the sand pit, each with a red and a blue sled at its foot.
   - Expected: both sleds left two grooves each on the left box. The right box is clean.
3. **Stop**. Select `[Surfaces] Snow mesh (no trails)`, open **Mesh Renderer** and tick **Receive Trails**. Press **Play**.
   - Expected: both boxes now have grooves.

![Left: Receive Trails on. Right: off](SMP-87/trails.jpg)

## Run by the agent

- The picture: `scene.capture` after 5 s of play, OpenGL.
- `Showcase_Surfaces_SledsLeaveTrailsOnTheSnowMeshThatAsksOnly` plays the saved scene for 5 s, on Bullet and Jolt.
- Scenarios `shots/overview` and `shots/surfaces` pass with their old baselines, `areas/surfaces` too.
- Not run: steps 2 and 3 in an editor window.
