# TLG-59: FPS arena demo with enemies (TLG-13a)

A new template, **FPS arena** (id `fps`): a walled 30 × 30 m arena, a first-person player with a gun, and three
waves of enemies (red Rushers, blue Shooters) that find their way round the cover with the engine's navigation, chase
the player and attack it. See `docs/samples.md`, section *FPS arena*.

## What the agent checked headlessly

- `FpsArenaTemplateTest` builds the real scene and plays it on Bullet with the engine's navigation, AI, combat,
  locomotion and character systems:
  - the baked navigation climbs a ramp to the platform and goes round the cover;
  - wave 1 sees or is sent at the player, chases it (states CHASE and ATTACK) and hurts it within 20 s;
  - the player's gun, aimed at an enemy's chest, kills it;
  - with the real `arena.kts`: killing wave 1 announces wave 2, which 4 s later leaves the holding pen for its spawn
    points; the wave, enemies-left and score texts follow; clearing all three waves shows the win text. Enemies
    removed 5 s after their death still count as down;
  - with `arena.kts`: a hit on the player lowers the *Health* text to the player's health; its death shows
    *You fell on wave 1. Score 0.* (health 0, clock stopped) and killing every enemy afterwards does not win;
    pressing `fps.restart` asks the engine for exactly one restart (the restart itself, `ctx.scene.restart()`, is the
    pause menu's Restart, tested by SCR-24's `ScriptHealthRestartTest`).
- `TemplateHudStringsTest`: every HUD key has text in a new project.
- `TemplateRegistryTest`, `TemplatePauseMenuTest`, `TemplateInputActionsTest` (`arena.kts` reads only `fps.fire` and
  `fps.restart`, no raw keys), `ProjectManagerCreateTest`.
- `tools:cli`: `CreateTemplatesTest` creates, validates and runs the project headless; `SampleExportTest` exports it
  and loads its scene from the pack alone.

The steps below need the editor and were **not run by the agent**.

## A. Create and open

1. **File > New Project**. Pick **FPS arena** in the template list (crosshair icon).
   - Check: its description reads *A first-person shooter: survive three waves of enemies…* (in French: *Arène FPS*).
2. Create it. The scene **Arena** opens.
   - Check: the hierarchy has `Floor`, four walls, `Platform`, `Ramp_West`, `Ramp_East`, `Cover_1..5`, `Crate_1/2`,
     `Holding pen`, `Navigation`, `Player` (child `Gun`), `Camera`, `Enemy_1_0` … `Enemy_3_7` (16 enemies), `Hud`,
     `ArenaController` and `Instructions`.
   - Check: in the viewport, three tinted humanoids stand in the arena (two red, one blue) facing the player's start;
     the 13 others stand in a row on the pen far below the floor.

## B. Look and shoot

1. Press **Play**.
   - Check: the view is first person at eye height; the cursor disappears (captured); a white `+` is at the centre.
   - Check: the HUD shows *Health 100*, *Score 0* (top left), *Wave 1 / 3*, *Enemies left 3*, *Time 0:00* (top right)
     and *Wave 1: fight!* in the middle. The how-to-play panel lists move, look, fire, run, jump, restart.
2. Move the mouse.
   - Check: the view turns left and right and tilts up and down (not past straight up or down).
3. Walk with W A S D, run with Shift, jump with Space.
   - Check: walking strafes relative to where you look.
4. Click the left mouse button.
   - Check: the crosshair flashes orange for each click.
5. Press Esc.
   - Check: the cursor comes back. Click in the game view to capture it again.

## C. Fight and win

1. Wait 2 s after Play.
   - Check: the three enemies come at you: the red ones run straight in round the cover, and the blue one stops at
     about 12 m and side-steps while it fires. The enemies-left count is 3.
2. Let a red one reach you.
   - Check: it stops next to you and swings; it does not walk through cover boxes.
3. Aim at an enemy's body and click.
   - Check: a red one falls after 2 hits, a blue one after 3. It goes limp (ragdoll) and disappears about 5 s later.
     Each kill adds 100 to the score and lowers *Enemies left*.
   - Check: a hurt blue one (under a quarter of its health) runs away for a few seconds, then comes back.
4. Kill the last of wave 1.
   - Check: the score gains 250 more; the middle text reads *Wave 2 incoming!*; about 4 s later five enemies appear
     at the arena's corners, sides and on the platform, *Wave 2 / 3*, *Enemies left 5*, *Wave 2: fight!*.
5. Climb a ramp onto the platform.
   - Check: enemies follow you up the ramps.
6. Clear wave 2 (5 enemies), then wave 3 (8 enemies).
   - Check: after the last one, the middle text reads *Arena cleared in m:ss! Score N. R to play again*, and the
     timer stops.
7. Press **R**.
   - Check: the arena starts again: all waves back (wave 1 in the arena, the others in the pen), score 0,
     time 0:00, *Health 100*.
8. Open the pause menu and click **Restart**.
   - Check: the same restart.

## D. Lose and restart

1. Play and let the enemies hit you without shooting back.
   - Check: *Health* drops with each hit (12 per red swing, 5 per blue shot).
   - Check: at 0 the middle text reads *You fell on wave 1. Score 0. R to try again*, the timer stops and the
     enemies stop attacking.
2. Press **R** (gamepad: Y).
   - Check: the arena starts again: *Health 100*, score 0, time 0:00, wave 1 in place and sent at you after 2 s.
3. Mid-fight (before any end), press **R**.
   - Check: the arena restarts the same way.

## E. Export

1. **File > Export Project** (defaults), then run the exported game.
   - Check: the same arena, first-person look, enemies that chase and attack, waves and win text as in Play.

## F. French

1. In the pause menu, switch the language to French.
   - Check: the HUD reads *Santé*, *Vague 1 / 3*, *Ennemis restants*, *Temps*, and the hints *Vague 1 : combattez !*,
     *La vague 2 arrive !*, *Arène nettoyée en …*, *Vous êtes tombé à la vague …*, *R pour réessayer*.
