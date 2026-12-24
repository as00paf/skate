# Weapons

The Weapons window edits the game's weapons, saved in `Assets/Data/game.weapons` (one file per game). Open it from **View > Windows > Project > Weapons**.

## Edit weapons

**Add Weapon** adds one. Open a weapon to set its **Id**, its **Kind** (hitscan hits instantly along a ray, projectile launches a flying shot), its **Damage**, **Fire mode** and **Rounds per minute**, its **Pellets** and **Spread** (a shotgun), its **Range** and damage falloff, and its magazine, ammo item and reload. A projectile weapon also shows the projectile's prefab, speed, gravity, lifetime and splash: the blast's radius, damage and push. A blast hurts characters, breaks props and pushes bodies unless a wall shelters them, and hurts its shooter at half damage. Under **Sounds**, name a sound file for the shot, dry fire, reload, impact or explosion; an empty field plays the built-in sound and `none` plays nothing. **Recoil** is how many degrees each shot pushes a first-person view up. **Up**, **Down** and **Remove** reorder and delete weapons. Each edit is **one step you can undo** with Ctrl+Z. An invalid set (blank or repeated ids, a rate, magazine or damage of 0 or less, an unknown ammo item) is refused and the reason is logged.

## Weapon classes and throwables

These fields are in the `.weapons` file and in `weapon.define`; the window does not show them yet.

- `weaponClass`: `PISTOL`, `SMG`, `RIFLE`, `SHOTGUN`, `SNIPER`, `LAUNCHER` or `THROWN`. In Play, **1** takes the next rifle, SMG, shotgun or sniper, **2** the next pistol, **3** the next launcher and **4** the next throwable.
- `projectile.contact`: `DETONATE` goes off at the first hit, `BOUNCE` bounces (`bounciness`) and rolls, `STICK` stays on what it hits and moves with it.
- `projectile.fuseSeconds` sets it off that long after the throw. With `projectile.remote` it waits until the player presses the **Aim Action** with that weapon in hand, or a script asks the holder. One that bounces or sticks needs a fuse or `remote`.
- `projectile.liftDeg` throws it that many degrees above the aim.
- `projectile.flash`: `radius` and `seconds`. It whites out the player's screen and blinds AI characters who look towards it; walls stop it.
- `projectile.area`: a fire, smoke or gas left on the ground, with `radius`, `seconds`, `growSeconds`, `damagePerSecond`, `damageType`, `blocksSight` (AI characters do not see through it) and `prefab` (its look; empty for built-in flames or smoke).

An **Area Effect** component makes the same fire or smoke anywhere in a scene.

## Give weapons to objects

Add a **Weapon Holder** component to the player or an enemy and pick its weapons from the ones defined here in the Properties window. When its character dies, the weapon in hand falls to the ground as a pickup with the rounds left in it, shown by the weapon's **Dropped prefab**; turn **Drop on Death** off to keep it. The player aims down sights while its **Aim Action** is held (right mouse button by default): the view zooms in, shots spread less and it walks slower. The player sets mouse, stick and aimed sensitivity on the pause menu's **Camera** page. A **Weapon Pickup** component gives a weapon and ammo to whoever touches it, and a **Projectile** component is on the shot a projectile weapon spawns.

## Show the weapon in hand

A **Weapon Pose** component on an animated humanoid puts its hands on its weapon: aim, recoil, reload, throw, and fists when a first-person player has none. For each weapon, add a child object with the weapon's model and a **Held Weapon** component, and set its **Weapon**, the grip of each hand, the sight and the magazine, in metres in the model's space (barrel along +Z). Only the weapon in hand shows. An empty **Weapon** is always in hand, for a character without a Weapon Holder.

For what a first-person player sees of themselves, add a second humanoid under the player and turn on **First Person** in its Weapon Pose: only its arms draw, in front of the player's first-person camera. The FPS arena template has both.

## Bullet impacts

A bullet leaves a hole and throws up particles where it hits. The **Surface** of the hit object's material picks them: wood, metal and concrete each have their own. Water and loose ground such as sand get particles only, so do objects that can move, and characters get neither.

## Explosions

Every blast shows a flash, a fireball, sparks and smoke, sized by its radius, and dust in the colour of the surface it went off against. Thrown weapons, rockets and props with an **Explosion Radius** (Destructible component) all use it. To give a weapon its own look, set its **Blast prefab** to a prefab with particle emitters: they play once, with the prefab's +Y pointing off the surface.

## From the command line

The same actions exist as operations for the CLI and MCP: `weapon.list` and `weapon.define`.
