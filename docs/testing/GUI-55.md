# GUI-55: ammo widget and crosshair

Needs a new project (older projects keep old assets). The FPS Arena weapons arrive with GPL-90g; until then use any scene with a player.

1. New project, open a scene with a controlled player (a `PlayerController` object).
2. Add `WeaponHolderComponent` and `InventoryComponent` to it; add a `.weapons` asset with a weapon (`ammoType` set, `spreadDeg` 2) and list its id in the holder's `weapons`. Put the ammo item in the inventory.
3. Press Play: the crosshair shows at the centre and the ammo block at the bottom right (name, `magazine / reserve`).
4. Fire: the magazine count drops and the crosshair ticks kick open for a moment.
5. Reload: a yellow bar fills, then the magazine refills and the reserve drops.
6. Remove the weapon from the holder: both widgets hide.
