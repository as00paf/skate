# TLG-75: Marble Run, Falling Blocks, Big Island and Parkour read project actions

Marble Run, Falling Blocks, Big Island and Parkour (and Racing, already) now declare their controls as project input actions
in `Assets/Data/input.actions.json`, with keyboard and gamepad defaults, and their scripts read those actions instead of
raw keys. Keyboard play is unchanged; a gamepad now works too.

Use a gamepad with the Xbox layout (A at the bottom). Projects made before this change keep their old scripts:
create new ones.

## Steps

1. In the editor, create a new project from each of the templates **Marble Run**, **Falling Blocks**, **Big Island** and
   **Parkour** (File > New Project).
2. In each project open **Key Bindings** (Project Settings > Input). The template's actions are listed under its own
   category (*Marble Run*, *Falling Blocks*, *Big Island*, *Parkour*), each with a keyboard and a gamepad binding:
   - Marble Run: `marble.move_x`, `marble.move_y`, `marble.jump`, `marble.restart`.
   - Falling Blocks: `blocks.left`, `blocks.right`, `blocks.soft_drop`, `blocks.hard_drop`, `blocks.rotate`,
     `blocks.rotate_back`, `blocks.pause`, `blocks.restart`.
   - Big Island: `bigisland.break`, `bigisland.throw`, `bigisland.save`, `bigisland.load`.
   - Parkour: `parkour.restart`.
3. **Marble Run**, Play with the keyboard: W A S D or the arrows roll, Space jumps, R restarts at level 1. Then with
   the gamepad: the left stick or the D-pad rolls (a slight tilt rolls slowly), A jumps, Y restarts.
4. **Falling Blocks**, Play with the keyboard: Left/Right move (hold to slide), Up or X rotate, Z rotate back, Down soft drop,
   Space hard drop, P pause, R restart. Then with the gamepad: D-pad left/right move (hold to slide), A rotate, B rotate
   back, D-pad down soft drop, D-pad up hard drop, Back pause, Y restart. Start opens the pause menu. Lose a game: on the
   game-over screen R or Y starts a new game.
5. **Big Island**, Play: aim the crosshair at a crate on the plateau. B or gamepad X breaks it; T or gamepad Y throws
   it. F6 or D-pad left saves (*Game saved*), F9 or D-pad right loads. Flying the camera is keyboard and mouse only.
6. **Parkour**, Play: run off the start, then press R: the runner is back at the start. Run again, then press gamepad Y:
   same. The runner's own moves (stick, A jump, etc.) are unchanged.
7. In one project, rebind an action in Key Bindings (for example `marble.jump` to J), Play: the new key works and the old
   one does not.

## Automated

- `TemplateInputActionsTest` (root `:test`): every template's actions are valid, clash with no engine action, have a
  keyboard and a gamepad default, and its scripts read no raw keys and exactly its actions.
- `ProjectInputActionsTest`: a new project from those templates holds their actions and points at them.
- `MarbleRunPlayTest`: the keyboard bot plays the three levels through the actions; a gamepad rolls, jumps and restarts.
- `FallingBlocksTemplateTest`, `ParkourSampleTest`, `BigIslandSampleTest` (`tools:cli`): the generated projects play through
  the actions, keyboard and gamepad.

The on-screen controls text is still fixed English text: it is built from the bindings in TLG-64, after GUI-35 and
INP-28. F6 and F9 may show as "Key 295" / "Key 298", and gamepad buttons by number, until INP-28 names them.
