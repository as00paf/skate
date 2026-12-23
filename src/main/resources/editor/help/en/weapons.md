# Weapons

The Weapons window edits the game's weapons, saved in `Assets/Data/game.weapons` (one file per game). Open it from **View > Windows > Project > Weapons**.

## Edit weapons

**Add Weapon** adds one. Open a weapon to set its **Id**, its **Kind** (hitscan hits instantly along a ray, projectile launches a flying shot), its **Damage**, **Fire mode** and **Rounds per minute**, its **Pellets** and **Spread** (a shotgun), its **Range** and damage falloff, and its magazine, ammo item and reload. A projectile weapon also shows the projectile's prefab, speed, gravity, lifetime and splash: the blast's radius, damage and push. A blast hurts characters, breaks props and pushes bodies unless a wall shelters them, and hurts its shooter at half damage. **Recoil** is how many degrees each shot pushes a first-person view up. **Up**, **Down** and **Remove** reorder and delete weapons. Each edit is **one step you can undo** with Ctrl+Z. An invalid set (blank or repeated ids, a rate, magazine or damage of 0 or less, an unknown ammo item) is refused and the reason is logged.

## Give weapons to objects

Add a **Weapon Holder** component to the player or an enemy and pick its weapons from the ones defined here in the Properties window. When its character dies, the weapon in hand falls to the ground as a pickup with the rounds left in it, shown by the weapon's **Dropped prefab**; turn **Drop on Death** off to keep it. The player aims down sights while its **Aim Action** is held (right mouse button by default): the view zooms in, shots spread less and it walks slower. The player sets mouse, stick and aimed sensitivity on the pause menu's **Camera** page. A **Weapon Pickup** component gives a weapon and ammo to whoever touches it, and a **Projectile** component is on the shot a projectile weapon spawns.

## From the command line

The same actions exist as operations for the CLI and MCP: `weapon.list` and `weapon.define`.
