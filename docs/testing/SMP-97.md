# SMP-97: Parkour, stations for the moves that are missing

Nine stations at the end of rows 5 and 6. He cannot do most of these moves yet:
each station says what happens today. 5.12 to 5.16 are done since GPL-165: see `docs/testing/GPL-165.md`.

## Steps

Create a new project from the **Parkour** template and press **Play**.

1. Press **5**, then **Page Down** 11 times. Expected: "5.12 Back off a ledge, 2.0 m", a wall with a red slab behind him.
   Walk to the wall, **Space** to hang, then **S** and **Space**. Expected: he jumps back and catches the slab.
2. **Page Down**: 5.13, the same with a low deck 3 m from the wall. Expected: he lands on it.
3. 5.14 and 5.15 (a yellow wall), 5.16 (a ladder): climb, then press **Space**. Expected: he jumps back onto
   the slab or the deck.
4. 5.17 and 5.18: walk to the edge of the red block, stop, press **Ctrl**. Expected: he crouches and stays up.
5. Press **6**, then **Page Down** 16 times: 6.17, a yellow wall 4 m wide. Climb half way, then hold **D** or **A**. Expected: he
   holds still; with **W** he goes straight up and onto the top.
6. **Page Down**: 6.18, a pole with a red deck behind it. Walk to it, **Space**, then hold **W**. Expected: he stops with his feet
   a little under the deck's top and holds on.
7. Press **L** three times. Expected: line A, line B and the yard as before (they moved 10 m to the left).

![5.12, 5.13, 5.16, 5.17, 6.17, 6.18](SMP-97/stations.jpg)

## Run by the agent (2027-01-01)

`ParkourLabRows4To6Test` (Bullet) and `ParkourLabHoldsOnJoltTest` play all nine with a tester's keys. An exported game in a window, in
English, with `docs/testing/SMP-97.jsonl`: the pads only, no moves. Not run: the French signs in a window, a gamepad.
