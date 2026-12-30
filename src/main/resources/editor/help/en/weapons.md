# Weapons

The Weapons window edits the game's weapons, saved in `Assets/Data/game.weapons` (one file per game). Open it from **View > Windows > Project > Weapons**.

## Edit weapons

**Add Weapon** adds one. Open a weapon to edit it; its fields are in groups, and a group or field shows only when it changes something for that weapon: a pistol shows no projectile, and **Bounciness** shows only for a projectile that bounces.

- At the top: its **Id**, its **Class** (see below) and its **Kind**. Hitscan hits instantly along a ray; projectile launches a flying shot.
- **Firing**: **Damage**, **Fire mode**, **Rounds per minute**, **Pellets** and **Spread** (a shotgun), and, for hitscan, **Range** and damage falloff. **Recoil** is how many degrees each shot pushes a first-person view up.
- **Aiming down sights**: how much the view zooms (**Aim zoom**), how long it takes (**Aim seconds**), and the share of the spread and of the walk speed left while aiming.
- **Ammo and reload**: the magazine, the ammo item and the reload.
- **Sounds**: a sound file for the shot, dry fire, reload, impact or explosion. An empty field plays the built-in sound and `none` plays nothing.

**Up**, **Down** and **Remove** reorder and delete weapons. Each edit is **one step you can undo** with Ctrl+Z. A value that cannot be used is not saved: a yellow line under the field says why, until your next valid edit. Refused values are a blank or repeated id, text in a number field, a rate, magazine, damage or aim zoom of 0 or less, and an ammo item or a prefab that does not exist. The arrow of those last two lists what the project has.

Weapon Holder, Weapon Pickup and Held Weapon components in scenes and prefabs follow a change of the **Id**. Scripts do not: the console names those that still use the old id.

## Weapon classes

The **Class** is a pistol, SMG, rifle, shotgun, sniper rifle, launcher or throwable. It decides the **Slot** shown under it. In Play, **1** takes the next primary (rifle, SMG, shotgun, sniper rifle), **2** the next sidearm (pistol), **3** the next heavy (launcher) and **4** the next throwable.

## Projectiles and throwables

These groups show when the **Kind** is **Projectile**. For a grenade, also set the **Class** to **Throwable**.

- **On contact**: it goes off at the first hit, bounces and rolls, or sticks to what it hits and moves with it.
- **Fuse seconds** sets it off that long after the throw. With **Remote trigger** it waits until the player presses the **Aim Action** with that weapon in hand, or a script asks the holder. One that bounces or sticks needs a fuse or the remote trigger, so it is given a 3 second fuse when it has neither.
- **Throw lift** throws it that many degrees above the aim.
- **Blast**: its radius, damage and push, and the prefab it shows (empty for the built-in fireball). A blast hurts characters, breaks props and pushes bodies unless a wall shelters them, and hurts its shooter at half damage.
- **Flash**: its radius and seconds. It whites out the player's screen and blinds AI characters who look towards it; walls stop it.
- **Smoke, fire or gas**: what is left on the ground. Set its radius, how long it lasts and grows, its damage per second, whether it **blocks sight** (AI characters do not see through it) and the prefab of its look (empty for built-in flames or smoke).

A radius of 0 turns a blast, a flash or an area off. An **Area Effect** component makes the same fire or smoke anywhere in a scene.

## Command line

`weapon.define` replaces the whole set with the text of a `.weapons` file, which lists every field: copy `Assets/Data/game.weapons`, change it and send it back as `{"weapons": [...]}`. The names in the file are `weaponClass`, `aim` (`zoom`, `seconds`, `spreadScale`, `moveScale`), `recoil` and `projectile` (`contact`, `bounciness`, `fuseSeconds`, `remote`, `liftDeg`, `flash`, `area`). `weapon.list` shows the class and slot of each weapon.

## Give weapons to objects

Add a **Weapon Holder** component to the player or an enemy and pick its weapons from the ones defined here in the Properties window. When its character dies, the weapon in hand falls to the ground as a pickup with the rounds left in it, shown by the weapon's **Dropped prefab**; turn **Drop on Death** off to keep it. The player aims down sights while its **Aim Action** is held (right mouse button by default): the view zooms in, shots spread less and it walks slower. The player sets mouse, stick and aimed sensitivity on the pause menu's **Camera** page. A **Weapon Pickup** component gives a weapon and ammo to whoever touches it, and a **Projectile** component is on the shot a projectile weapon spawns.

## Show the weapon in hand

A **Weapon Pose** component on an animated humanoid puts its hands on its weapon: aim, recoil, reload, throw, and fists when a first-person player has none. For each weapon, add a child object with the weapon's model and a **Held Weapon** component, and set its **Weapon**, the grip of each hand, the sight and the magazine, in metres in the model's space (barrel along +Z). Only the weapon in hand shows. An empty **Weapon** is always in hand, for a character without a Weapon Holder.

For what a first-person player sees of themselves, add a second humanoid under the player and turn on **First Person** in its Weapon Pose: only its arms draw, in front of the player's first-person camera. The FPS arena template has both.

## Bullet impacts

A bullet leaves a hole and throws up particles where it hits. The **Surface** of the hit object's material picks them: wood, metal and concrete each have their own. Water and loose ground such as sand get particles only, so do objects that can move, and characters get neither.

## Explosions

Every blast shows a flash, a fireball, sparks and smoke, sized by its radius, and dust in the colour of the surface it went off against. Thrown weapons, rockets and props with an **Explosion Radius** (Destructible component) all use it. To give a weapon its own look, set its **Blast prefab** to a prefab with particle emitters: they play once, with the prefab's +Y pointing off the surface.

## Write the texts

The **Text** field under a key holds what the player reads, in the game's current language. While a key has no text, a yellow line says that the player sees `!!key!!`: write the text there. It is saved at once in `Assets/strings.properties`, or in `strings_fr.properties` when the game is in French and that file exists. You can undo it with Ctrl+Z.

## From the command line

The same actions exist as operations for the CLI and MCP: `weapon.list`, `weapon.define` and `weapon.rename`. `text.list` lists these texts and those that are missing, and `text.set` writes one.
