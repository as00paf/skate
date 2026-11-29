# GPL-40d: mount rider, mount placement and respawn as components and systems

Use a **new** project: a Skater saved before this change has no Mount Rider component, so it cannot get on the board (it still walks, bails and respawns).

1. Create a new project. MainScene opens. Select **Skater**: the inspector shows **Mount Rider Component** with Mount `Skateboard`, Range, Mount Offset, Ride Height, Start Mounted, Camera Framing (on) and the walk and ride camera distances and heights, then a read-only **Runtime** section (Mounted, Mount Distance). **Player Controller** has a new **Respawn Delay** row (0).
2. Press **Play**. Walk toward the board: Mount Distance drops as you get closer. Press **E** within 1.5 m: the skater steps onto the deck, the camera moves further back and lower, Mounted reads Yes. Ride, push, ollie and do a trick: the board spins with the trick as before. **E** again: the skater steps off, the board stays where it was and can be pushed around, the camera comes back in.
3. Stop. Set **Range** to 0.3 and press Play: E near the board does nothing until you stand almost on it. Set **Mount Offset** Z to 0.2: the board sits further forward under the feet. Undo (Ctrl+Z) restores each value.
4. Stop. Untick **Camera Framing** and press Play: the follow camera keeps the same distance on foot and riding.
5. Stop. Tick **Start Mounted** and press Play: the skater starts on the board (stand it next to the board first). Untick it again.
6. Ride into the pool of the Feature Showcase (or any Water object): the skater bails, then after about a second respawns standing still at the **SpawnPoint** (or where Play started if the scene has none). While the bail runs, Player Controller shows **Respawn In** counting down.
7. Walk into the water on foot: the skater respawns at once. Set **Respawn Delay** to 2 and walk in again: it waits 2 seconds first.
8. Add an empty object with a Rigid Body, a collider, Input State, Ground State, Player Controller (Behavior None), Locomotion and **Mount Rider** (Mount: any object with a Rigid Body). Press Play: it walks as before (only the skate behavior gets on and off a mount in this slice).
9. Switch the editor to French: every Mount Rider and new Player Controller label and tooltip is translated.
