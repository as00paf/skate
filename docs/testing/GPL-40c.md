# GPL-40c: on-foot locomotion as components

Use a **new** project: saved scenes from before keep a Skater without the Locomotion component (it still walks, with the values of its character config).

1. Create a new project. MainScene opens. Select **Skater**: the inspector shows **Locomotion Component** (walk and run speed, acceleration, jump, look sensitivity...) and **Player Controller** with a **Behavior** dropdown set to `skate`.
2. Press **Play** and walk with WASD or the left stick: walking, running (Shift or full stick) and turning feel as before. In the Locomotion **Runtime** section, State and Speed follow what the skater does.
3. Press **Space** while walking: a short wind-up, one jump, a landing, as before. Walk off a ledge: the skater falls after a brief moment (coyote time).
4. Stop. Set **Walk Speed** to 1 and **Jump Impulse** to 600, press Play: the skater walks slowly and jumps higher. Undo (Ctrl+Z) restores each value.
5. Press **E** near the board: the skater mounts and rides as before; **E** again dismounts and walks again.
6. In **Preset**, pick `skater.character.json`: the values return to the config's. **Save** stays disabled for this engine preset. Copy the file into the project's Data folder, pick the copy, change Run Speed, press **Save**: the file's `onFoot` section has the new value and the rest is unchanged.
7. Add an empty object with a Rigid Body, a collider, **Input State**, **Ground State**, **Player Controller** (Behavior **None**) and **Locomotion**. Press Play: it walks and jumps with the same keys, with no skate behavior.
8. Switch the editor to French: every Locomotion and Player Controller label and tooltip is translated.
