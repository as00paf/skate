# GPL-34: PlayerController inspector

The Player Controller inspector now has a **Water** section: *Water Response* is a dropdown with translated values
(None / Bail, FR Aucune / Chute), *Respawn Delay* is greyed out while the response is None, and *Respawn In* shows the
countdown of a pending respawn while the game runs.

The behaviour dropdown and the `configPath` asset field from the EDT-106 audit are gone because the component no
longer has those fields: GPL-40h made characters plain ECS components. The on-foot tuning and its preset file now sit
on the Locomotion component (preset picker, EDT-121).

## Steps

1. Open a Skate Game project (`MainScene`) and select the **Skater** object.
   - Expected: Player Controller shows a *Water* heading (hover: a tooltip), then *Water Response* = **Bail** and
     *Respawn Delay*, both with tooltips.
2. Set *Water Response* to **None**.
   - Expected: *Respawn Delay* is greyed out and cannot be edited. Ctrl+Z puts Bail back and the delay is editable again.
3. Drag *Respawn Delay* below 0.
   - Expected: it stops at 0.
4. Switch the editor language to French and select the Skater again.
   - Expected: *Eau*, *Réaction à l'eau* with the values **Aucune** / **Chute**, and French tooltips.
