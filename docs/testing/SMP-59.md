# SMP-59: the Feature Showcase has clouds

The Feature Showcase has a **Cloud Layer** over the whole scene and a **Clouds** area with weather buttons. An older
Showcase project keeps its old sky: create a new one.

## Setup

1. **File > New Project > Feature Showcase**, and wait for the scene to open.
2. In the project's graphics settings, keep the quality on **Medium** or higher. On **Low** the clouds are flat.

## In the editor, before Play

1. Look up at the sky. White clouds show after one to three seconds. The rest of the sky is a plain blue gradient.

## In Play

1. Press **Play**. In **Demo areas** at the left, the **Rendering** zone is open. Click **Clouds (weather buttons,
   drifting shadows)**. The camera flies to a white post and looks up, and a panel opens at the bottom: `Sky covered:
   30 %, density x1.0`.
2. Click **Cloudy**. For 6 seconds the line says `Changing...` and clouds fill the sky. It ends at `75 %, density x1.5`:
   a grey, almost closed sky.
3. Click **Foggy**: low, flat, soft clouds, 60 %, x0.8. Click **Sunset**: tall separate clouds, 40 %, x1.0. Click
   **Clear Day**: back to 30 %, x1.0. The sun, the colour of the sky and the fog do not change: these buttons change only
   the clouds.
4. Click **Cloudy**, then **Clear Day** two seconds later. The clouds turn back from where they are, without a jump.
5. Click **Cycle wind** at the top right a few times. In the storm step the clouds drift clearly faster, and calm slows
   them down.
6. With the storm wind and **Clear Day**, click **Overview**. Patches of shade drift over the coloured floors. This is
   slow, because one cloud is hundreds of metres wide: give it a minute.
7. Click **Clouds** again, then **Close**: the panel goes away. Open it once more and click **Lights**: it goes away too.
8. Press **Stop**: the clouds are those of Clear Day again.
9. Switch the language to French: the area, the panel and its buttons are in French (**Nuages**).

The text at the top of the screen now has a dark edge, so it stays readable over white clouds.

## Automated (run by the agent)

- `FeatureShowcaseTypingTest`: clicks **Clouds**, **Cloudy** and **Lights** in the real scene: the panel opens, the clouds
  ease to 75 %, the line follows, the panel closes.
- `Scenarios/areas/clouds.scenario.json`: the scene plays without an error.
- Captures of the four presets from the area's view (two of them below).

## Images that change

`Scenarios/shots/overview` and `shots/surfaces` were taken again (new area, new sky, cloud shadows). The GPU comparisons
in `BackendParityHarness` turn the Showcase's clouds off: OpenGL draws them volumetric and the other backends flat.

![Clear Day](SMP-59/clear_day.jpg)
![Cloudy](SMP-59/cloudy.jpg)
