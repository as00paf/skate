# SMP-88: template smoke and dust take the scene's light

Only new projects get this. **Lit by the Scene** is now on for:

| Emitter | Template |
|---|---|
| Rocket's smoke trail (`Assets/Prefabs/Rocket.prefab`) | every template with the weapon set |
| `Dust` | Marble Run |
| `[Particles] Smoke`, `[Particles] Fountain` | Feature Showcase |

These stay unlit:

| Emitter | Why |
|---|---|
| `[Particles] Fire`, `[Particles] Sparks` (Showcase) | additive, they glow |
| Goal sparks, `GemBurst`, `GoalBurst` (Marble Run) | additive, they glow |
| `[Particles] Powder (own colour)` (Showcase) | unlit on purpose, to compare with `Powder (lit)` beside it |

## Steps

1. Create a **Feature Showcase** project and open the `FeatureShowcase` scene. Select the scene in the hierarchy, set
   **Time of Day** to 0 in **Day/Night Cycle** and press **Play**.
2. In *Demo areas*, click **+ Rendering**, then **Particles**. Expected: the smoke and the fountain are dark, the fire is bright.
3. Click **+ Characters**, then **Weapons**, and press **T**. Walk over the rocket launcher on the lane, press **3** until it is in
   your hands and fire. Expected: the smoke trail is as dark as what is around it.
4. Create a **Marble Run** project. Select the scene, add a **Day/Night Cycle** component, set **Time of Day** to 0, press **Play** and
   jump. Expected: the dust has the colour of the stone.

## Pictures

At midnight, before (top) and after (bottom). FPS arena, a rocket flying to the right:

![Rocket](SMP-88/rocket.jpg)

Marble Run, a jump. The lit dust is hard to see because it has the colour of the slab:

![Dust](SMP-88/marble-dust.jpg)

Feature Showcase, after. Left to right: fire, lit powder, smoke behind it, powder in its own colour, fountain:

![Particles](SMP-88/showcase-particles.jpg)

## Run by the agent

The pictures: `scene.capture` on new projects, OpenGL. The scenario `areas/particles` passes. Not run: the steps in an editor window.
