# ANI-30 — Per-state IK weights: manual test

A controller state says how much each IK chain of the character applies. When the state changes, the weight blends
over the transition's blend time, like the clips. No file is edited by hand.

## Setup

1. Open the **Feature Showcase** sample project.
2. In the Hierarchy, select **[Animation] IK Setup (select me: IkSetup chains)**. Its **IK Setup** has three chains:
   `Left foot`, `Right foot` and `Look`. Their targets are the three IK target objects next to it.

## Steps

1. **View > Windows > Assets > Animator.** Click **New**. With the IK character still selected, click **Use selected**:
   the clip lists now show its clips.
2. Rename the `Idle` state to `reach` and pick the character's walk clip in **Clip** (its only clip). Right-click the graph > **Add state**,
   rename it `free` and give it the same clip.
3. Select `free`. Under **IK weights**, a hint says that chains not listed apply fully. Open **Add IK weight**: it
   offers `Left foot`, `Right foot` and `Look`. Pick `Left foot`, then `Look`. Both rows show `0.00`. Only `Right foot`
   is left, so the picker turns into a **+ IK weight** button.
4. Drag the `Look` weight to `0.50`. Rename the `Left foot` row to `Left fot`: a warning says the character has no chain
   with that name. Press **Ctrl+Z** to bring back `Left foot`. Each change is one undo step.
5. In **Parameters**, click **+ Trigger** twice and rename the triggers `letGo` and `grab`.
6. Make the transition `reach` → `free` with the condition `letGo` **is set**. Untick **Wait for the end of the clip**
   and set the blend time to **1.5** s. Make `free` → `reach` with `grab` **is set**, the same untick, and **1.5** s.
7. Click **Use on <character>**, then **Save**.
8. Press **Play**. Select `free` in the graph: each IK weight row shows **Now: 1.00**, because `reach` lists no
   weights. The left foot is on its marker, and the head looks at its marker.
9. Click **Fire** on `letGo`. Over 1.5 s the left foot slides off its marker back into the walk, the head turns half
   way back, and **Now** goes from 1.00 down to 0.00 (`Left foot`) and to 0.50 (`Look`). The right foot stays on its
   marker the whole time.
10. Click **Fire** on `grab`: the foot and the head blend back to their markers over 1.5 s.
11. Fire `letGo`, then fire `grab` about half way through the blend. The foot turns back from where it is, without a
    jump.
12. Stop. Open `Assets/Animations/New Controller.controller.json` in a text editor (just to look): the `free` state has
    `"ik": { "Left foot": 0.0, "Look": 0.5 }`.

## Expected

- The weights blend over each transition's blend time, and a blend that is interrupted continues from what is on
  screen.
- Chains that a state does not list stay at full weight.
- The **Help** (`?`) of the Animator window describes IK weights (step 6) in English and French.

## Automated

`cmd.exe /c gradlew.bat :test --tests "*StateIkWeightsTest" --tests "*IkSetupTest" --tests "*AnimatorWindowControllerTest" --tests "*AnimatorWindowBlendTreeRenderTest"`
