# SMP-4: Feature Showcase breath meter and interaction prompt (script-driven game UI)

GPL-92 removed the skate HUD, so the breath meter and the "Pick up" prompt were gone from the showcase. They are back
as ordinary game UI: two hidden labels on the showcase overlay (`[UI] Canvas` > `Hud` > `PromptLabel`, `BreathLabel`)
that the script `Assets/Scripts/ShowcaseHud.kts` on `[UI] HudController` fills from the gameplay events
`interaction.focus` and `swim.breath` (SCR-30 sends every gameplay event to scripts). No HUD code.

Checked headless by the agent (`FeatureShowcaseHudTest`, on the real showcase scene and the real script): both labels
start hidden; a `BreathChanged` shows "Breath 73%", the warning switches to the red "surface!" text, a full breath hides
it; walking the Items player to the hat (real `InteractionSystem`) shows the pickup prompt and walking away hides it;
the chest's focus switches it to "Open"; every key exists in English and French. Not run by the agent: the steps
below in the running editor (the on-screen look and the `{action:interact}` key name).

## Steps (editor)

1. Create a new project from the **Feature Showcase** template (an existing showcase project does not get the new
   script: create a new one), open its scene and press **Play**.
2. Check: nothing new on screen yet (both labels are hidden until their events arrive). In the Hierarchy, `[UI]
   HudController` exists and `[UI] Canvas` > `Hud` holds `PromptLabel` and `BreathLabel`. On the first Play the
   scripts compile for a few seconds ("Compiling scripts…" in the status bar).
3. **Prompt:** click **Items** in the legend, then take control of `[Items] Player` (**T**, as in the area's name).
   Walk forward (W) up the lane towards the red hat. When the hat is in reach, bottom centre of the screen reads
   **"F: Pick up"** (the key name comes from the interact binding). Press **F**: the hat is taken and the prompt hides
   (nothing in reach). Walk to the brown `[Items] Chest`: the prompt reads **"F: Open"**; walk away and it hides.
4. **Breath meter:** click **Swim** (or **Surfaces**), take control of `[Surfaces] Skater` (**T**), walk it into the
   basin and dive with **Ctrl**. While the head is under, bottom centre reads **"Breath 99%"** and counts down. Below
   30 % it turns red and reads **"Breath 29%: surface!"**. Rise with **Space**: it counts back up and hides when
   the breath is full.
5. Switch the game language to French (pause menu > Language) and repeat 3 or 4: **"F : Ramasser"**,
   **"Souffle 73 %"**, **"… : remontez !"**.
