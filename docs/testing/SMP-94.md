# SMP-94: Parkour, the test area (12 rows, two free lines, a yard)

## Steps

Create a new project from the **Parkour** template and press **Play**. Green blocks are inside a move's limit, orange ones at it, red
ones past it, yellow ones are climbed and purple ones move.

1. Look to the left of the start. Expected: rows of coloured blocks beyond a bridge, each row with its name. The course on the right is
   as before.
2. Press **1**. Expected: he stands on a blue pad in front of a low green step; the HUD says "1.1 Step 0.1 m, walks and runs up".
3. Press **Page Down** a few times, then **Page Up**. Expected: he goes from pad to pad, and the HUD and the text on the floor name the
   station.
4. Press **2** to **9**, **0**, **-** and **=**. Expected: the first station of rows 2 to 12.
5. At 3.2 (**3**, Page Down) hold **W** and **Shift**. Expected: he vaults the box. Press **R**: he is back on the pad.
6. Page Down to 3.4 and run at it. Expected: he stops, as the HUD says.
7. At 4.3 (**4**, Page Down twice) walk to the wall, press **Space**, then **W**. Expected: he hangs, then climbs on top. Press **R** and
   run at it with **Space** about 2.5 m before the wall. Expected: he runs up it.
8. Try any other station: the HUD's second line is what should happen.
9. Moving ground (row 12, also PHY-110's test). Press **=**: walk onto the purple platform and let go. Expected: he stands still and is
   carried over the pit. Walk about and jump on it: he lands where he left it. **Page Down**: the same at 3 m/s; then a lift, and a
   platform that turns him round. **R** puts the platform back at its start; it leaves 2.5 s later.
10. Page Down to 12.6 and 12.8, and hang from the purple ledge and bars. Expected for now, as the text says: they move on and he stays
    in the air where he caught them (GPL-153).
11. Press **-**, Page Down to 11.10, walk in, press **Ctrl** and hold **W**. Expected: he dives and swims through the tunnel, in the
    swimming pose.
12. Press **L**. Expected: line A, a long lane with numbered moves A1 to A8. Hold **W** and **Shift** all the way and do what the floor says:
   **Ctrl** at the slide bar, **Space** at the gap, 2 m before the wall and beside the last wall. Expected: he never has to stop.
13. Press **L** again. Expected: line B, on high decks: wall, gap, beam, swing (jump at least 1.2 m before the bar, let go with **Space** while he
    still rises), monkey bars, ledge, dive. Under water hold **Space** to come up, and press it at the far edge to climb out. If he falls, **R**.
14. Press **L** again. Expected: the yard, with something for every move, and no goal.
15. Press **L** once more. Expected: he is back at the start of the course, and running starts the clock.

On a gamepad the D-pad does the same: left and right for stations, up and down for rows.

The look: the ground is tiles of 1 m, in the pits too, so a length can be counted; far rows fade in haze; the HUD's hint, and
a station's title and second line, stand on a dark panel and can be read in front of a yellow wall (6.2: press **6**, Page Down).

## All stations without playing

`skate test <project>` plays all 158 stations with the keys above and fails when one does not end as its label says.

## Pictures

![The look: tiles, haze, panels; one in French](SMP-94/look.jpg)

![Start, slopes, vault, walls](SMP-94/rows.jpg)

![Rows 5 to 12](SMP-94/rows-5-12.jpg)

![In French: moves of rows 5 to 12](SMP-94/moves-5-12-fr.jpg)

![In French: vault and hang](SMP-94/moves-fr.jpg)

![Line A, line B, yard](SMP-94/lines.jpg)

## Run by the agent (2026-12-31)

The look: an exported game in a window (1920 x 1200), in English and French, ten stations and the start. Frame rate without a cap on
this PC, jumping between rows: median 3.75 ms a frame, 1% low 88 fps.

Rows 5 to 12: an exported game in a window, `docs/testing/SMP-94-rows.jsonl` in English and `SMP-94-moves.jsonl` in French, and all 158
stations headless on Bullet. Not run: a gamepad, the rows on Jolt, and steps 9 to 11 by hand (walking about and jumping on the platform).

Lines and yard: an exported game in a window with `docs/testing/SMP-94-lines.jsonl`, both lines end with `PASS` in the log. Headless, line A
takes 12.3 s and line B 21.8 s, and every move works once in the yard.


An exported game in a window with `docs/testing/SMP-94.jsonl`, in English and French (set in the project, not in the pause menu), and
`skate test` on a new project (rows 1 to 4). Not run: a gamepad.
