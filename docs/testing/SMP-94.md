# SMP-94: Parkour, the test area (step 1: steps, slopes, vault, walls)

## Steps

Create a new project from the **Parkour** template and press **Play**. Green blocks are inside a move's limit, orange ones at it, red
ones past it.

1. Look to the left of the start. Expected: rows of coloured blocks beyond a bridge, each row with its name. The course on the right is
   as before.
2. Press **1**. Expected: he stands on a blue pad in front of a low green step; the HUD says "1.1 Step 0.1 m, walks and runs up".
3. Press **Page Down** a few times, then **Page Up**. Expected: he goes from pad to pad, and the HUD and the text on the floor name the
   station.
4. Press **2**, **3** and **4**. Expected: the first station of the slopes, the vaults and the walls.
5. At 3.2 (**3**, Page Down) hold **W** and **Shift**. Expected: he vaults the box. Press **R**: he is back on the pad.
6. Page Down to 3.4 and run at it. Expected: he stops, as the HUD says.
7. At 4.3 (**4**, Page Down twice) walk to the wall, press **Space**, then **W**. Expected: he hangs, then climbs on top. Press **R** and
   run at it with **Space** about 2.5 m before the wall. Expected: he runs up it.
8. Try any other station: the HUD's second line is what should happen.
9. Press **L**. Expected: he is back at the start of the course, and running starts the clock.

On a gamepad the D-pad does the same: left and right for stations, up and down for rows.

Known, and filed: a run is braked to a stand by a step of 0.3 to 0.45 m (GPL-153). The HUD text has no dark panel yet (the look is the
last step of the plan).

## All stations without playing

`skate test <project>` plays all 53 stations with the keys above and fails when one does not end as its label says.

## Pictures

![Start, slopes, vault, walls](SMP-94/rows.jpg)

![In French: vault and hang](SMP-94/moves-fr.jpg)

## Run by the agent (2026-12-31)

An exported game in a window with `docs/testing/SMP-94.jsonl`, in English and French (set in the project, not in the pause menu), and
`skate test` on a new project: 4 scenarios, 53 stations, all pass. Not run: a gamepad.
