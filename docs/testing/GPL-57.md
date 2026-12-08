# GPL-57: Picked-up scatter items are TAKEN

Lead decision: an item the player picked up does not come back. Two changes:

- **Pickup:** when a player picks up an item spawned by a terrain scatter rule (an Interactable with a Pickup), the
  interaction system first detaches it from the terrain (`ScatterItem.detach()`). The terrain records it as **taken**
  and then the item is removed. Before, it was simply destroyed, so the terrain recorded it as **destroyed**.
- **Respawn:** a scatter rule's **Respawn After (s)** now brings back destroyed items only. A taken item never comes
  back, whatever the setting. The setting's tooltip (EN and FR) says so.

No other gameplay code moves a scatter item to another parent today. Scripts already detach through
`ScatterItem.detach()` (SCR-18).

## Steps

No bundled scene scatters pickups, so this is covered by headless tests:
`ScatterPickupTest` (pick up, reload the chunk after three times the respawn time: still gone; a destroyed one comes
back) and `ScatterStateTest` (a taken record never expires).

To see it by hand:
1. In a project, give a terrain biome a scatter rule whose prefab has an **Interactable** and a **Pickup** with
   **Auto Pickup** on, for an existing item id, and set **Respawn After (s)** to 5.
2. Add a character with a **Player Controller** and an **Inventory**, press **Play** and walk over a few items.
   - Expected: they go into the inventory.
3. Walk far enough away for their chunk to unload, wait more than 5 s, come back.
   - Expected: the picked-up items are still gone. Items destroyed another way (a script's `scene.destroy`) are back.
