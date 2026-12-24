# ANI-44 test steps (the deck lock stands the feet on the board's foot sockets)

While the skater rides, the deck lock (`FootIkComponent`) now puts each foot on the board's `front foot` / `back foot`
socket (the `IkTarget` children GPL-39 added to the Skateboard prefab). A board without those sockets still uses the
component's **Front Foot Spot**, **Back Foot Spot** and **Deck Height** fields. Push step, board spin, ankle height
and foot roll work as before.

Scene: **MainScene** (skateboarding) of a project created after GPL-39, so its `Skateboard` has the sockets.

1. Open MainScene. In the hierarchy, expand `Skateboard`: it has `front foot`, `back foot`, `nose grab` and `tail grab`
   children (drawn as small spheres on the deck).
2. Press **Play** and ride a little (push, turn, ollie).
   - Check: the feet stand on the deck at the two foot spheres, as before this change (the sockets sit near the old
     default spots: 0.15 m in front of the centre, 0.2 m behind it).
3. Stop Play. Select `front foot` and move it 0.1 m toward the nose (Z) with the move gizmo. Press Play.
   - Check: while riding, the front foot now stands further toward the nose, on the moved sphere. Ollie: it stays
     there in the air and on landing.
4. Stop Play. Move `back foot` sideways (X) a few centimetres and press Play.
   - Check: the back foot stands on the moved sphere. Push: the back foot still steps to the ground and comes back to
     its socket.
5. Do a trick that spins the board (a shuvit).
   - Check: the board turns under the feet; the feet keep their places, as before.
6. Stop Play. Delete `front foot` (Ctrl+Z restores it afterwards). Select `Skater`, and in **FootIkComponent** set
   **Front Foot Spot** to 0.3. Press Play.
   - Check: the front foot now uses the field (0.3 m toward the nose). Hover the field: its tooltip says it is used
     when the board has no `front foot` socket (French too).

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.FootIkSystemTest"`
(`Mounted_FrontFootSocket_MovingItMovesTheLockedFoot_BackFootKeepsTheDeckField`,
`Mounted_BoardWithoutFootSockets_UsesTheDeckFields`, `Mounted_SpunBoard_SocketFeetKeepTheirSpotsUnlessTheyFollowTheSpin`,
`SocketGoal_IsTheSocketPlusTheAnkle_InTheDespunFrame`).
