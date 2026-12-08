# GPL-28: Combat, clothes and tattoos (GPL-24 slices c, f, g)

## Combat (slice c)

A new **Attack** component (Gameplay category) makes an object attack. `CombatSystem` resolves each attack with the
physics scene queries, and `HealthSystem` applies the hits (resistances included). There are three kinds:

- **Melee**: a swing (a sphere of **Radius** swept over **Range**) that hits the first thing it touches.
- **Ranged**: a shot (a ray over **Range**) that hits the first thing on its line. A wall that takes no damage stops it.
- **Area**: everything within **Radius** of the attack's start. The damage falls off to 0 at the edge.

An attack fires in two ways:
- when its **Action** is pressed, only while the character's Input State source is Local (so with Take Control);
- by itself every **Interval** seconds (a turret, a trap).

Each object has one Attack. A character with several attacks has one per child object, and its own input fires them;
they never hurt it. The combat actions are **G** (melee), **H** (ranged) and **V** (area). They appear in Key
Bindings › Game Actions under Combat. Scripts and game code can also publish an `AttackRequest`.

**Feature Showcase**:
- **Items** area (runs by itself in Play):
  - **[Combat] Turret** shoots a fire bolt at **[Items] Mannequin** every 2 s.
  - **[Combat] Hammer** swings at **[Combat] Target crate (melee)** every 1.5 s.
  - **[Combat] Mine** blasts **[Combat] Target crate (area)** every 3 s.
  - Each crate has 30 health and shatters when it reaches 0.
- **Animation** area:
  - The Walker has three attack children: **[Combat] Walker melee (G)**, **Walker shot (H)** and **Walker blast (V)**.
  - **[Combat] Sparring crate** (60 health) stands 0.9 m to its right (+X).

### Steps

1. Open **FeatureShowcase**, go to the **Items** area and select **[Combat] Turret**.
   - Expected: an **Attack** component with Kind **Ranged**, Interval 2, Damage 5, Damage Type `fire` and Range 6.
     Every field has a tooltip. The Mannequin has a capsule collider and Health 65.
2. Press **Play** and stay in the Items area. Select **[Items] Mannequin** and watch **Health › Current**.
   - Expected: it drops by 5 every 2 s. After about 4.5 s the melee crate shatters (3 hammer hits). After about 12 s
     the area crate shatters (the mine's blast).
3. Go to the **Animation** area. Take control of the Walker (**T**, GPL-62) and turn it right (+X) to face the
   sparring crate. Select the crate and watch its Health.
   - **G** (melee, in reach): −20.
   - **H** (shot, any distance up to 15 m): −10.
   - **V** (blast around the Walker): about −15 at that distance, less from farther away.
   - Expected: the crate shatters at 0. Without control (T again), G, H and V do nothing.
4. Stop.
   - Expected: everything is back, crates included.

### Not covered here

- No hit reactions or attack animations: attacks are instant. A game can play its own on `AttackResolved` /
  `DamagedEvent`.
- Multiplayer: attacks and health are not replicated yet.

## Clothes (slice f)

An item can now be **Skinned** clothes: a model exported on the same rig as the body (same bone names). When it is
equipped, `AppearanceSystem` remaps its joints onto the wearer's skeleton by bone name and the wearer's skeleton skins
it, so it follows every animation. An item whose bones the wearer lacks is refused: a warning names the missing bones
and nothing is drawn. While the item is worn, the wearer's mesh parts listed in **Hidden Parts** are hidden. They show
again when it is taken off.

Items can also change their own materials by name. In the item inspector, the new **Material Overrides** section
offers a colour, a roughness, a metallic value (each applied only when ticked) and a texture per material name. A new
**Appearance** component (Gameplay category) tints the character's skin material (**Skin Material**, **Skin Tint**).

The engine bundles **skate.jacket** (`Assets/Items/skate/jacket.item.json`, slot TORSO). Its model
`Models/skate_jacket.glb` is cut from the James body by `tools/scripts/skate_jacket.py`. The model's own colour is
blue; the item's override makes it **orange**.

### Steps

1. Open **FeatureShowcase**, go to the **Items** area and press **Play**.
   - Expected: **[Items] Mannequin** wears an orange jacket over its hoodie (torso and arms), plus the hat and glasses.
     The jacket bends with the idle animation; the arms do not poke through it.
   - Expected: the Mannequin's body is a warmer, darker tone than the other characters (its Appearance tint).
2. Still in Play, expand **[Items] Mannequin** in the Hierarchy.
   - Expected: an `Equip:TORSO` child with a Render component and no Bone Attachment (the hat and glasses children
     have one). Stop.
3. Go to the **Surfaces** area and press **Play**. Take control of **[Surfaces] Skater** (T), walk, then mount and ride
   the board.
   - Expected: the orange jacket follows every move, walking and riding.
4. Stop, then select **[Items] Mannequin** and open its **Appearance** component.
   - Expected: Skin Material `Ch06_body`, Skin Tint a light brown, both with tooltips.
   - Press Play, change **Skin Tint** to pure white: the tone goes back to the model's own colour at once (the whole body material changes: on James, skin and
     clothes share it).
5. In the Asset Browser, open **Items › skate › jacket.item.json** (or a project copy).
   - Expected: **Material Overrides (1)** lists `jacket` with Colour ticked (orange) and Roughness ticked (0.7).
   - **Add Override** adds `material`. Untick Colour on `jacket`, **Apply** (in a project copy), Play: the jacket is
     the model's own blue.
6. In a project item, set **Skinned** on and **Model** to a model whose bones are not the James bones (e.g. a static
   `.obj` with no skeleton). Equip it in Play.
   - Expected: nothing is drawn and the log says why (no skeleton, or the missing bone names).

### Known limit

- The James model is one mesh: its torso and arms are not separate parts. The jacket's **Hidden Parts**
  (`torso`, `arms`) therefore hide nothing on James. The jacket sits 12 mm above the body, so the hoodie does not
  show through in normal poses. Hiding works on any model whose parts carry those names. Splitting James into parts
  is an asset task.

## Tattoos (slice g)

A tattoo is a `*.tattoo.json` file: an RGBA image with a transparent background, placed in the UV space of a body
material's texture (UV offset, UV scale, rotation, opacity; UVs as in the model file, v down from the image top). By
default it goes on the wearer's skin material; **Target Material** in the file can name another one. The
**Appearance** component has a new **Tattoos** list (files, in order: a later one is drawn over an earlier one).
Whenever the list or the skin settings change, the tattoos are baked once into a texture for that character
(REN-32's compositor). There is no per-frame cost.

The engine bundles **star**: `Data/Tattoos/star.tattoo.json` with `Textures/tattoo_star.png`, an ink star outline
placed on the James skater's left cheek, beside the mouth.

### Steps

1. Open **FeatureShowcase**, go to the **Items** area, press **Play** and look at **[Items] Mannequin**'s face (the
   camera close, from the front).
   - Expected: a dark star outline on its left cheek (on your right as you face it), just beside the mouth. It moves
     with the face during the idle animation.
2. Go to the **Surfaces** area: **[Surfaces] Skater** has the same star (its Appearance has no tint: the model's own
   skin tone).
3. Stop. Select the Mannequin; its **Appearance** shows **Tattoos** with one entry,
   `engine:Data/Tattoos/star.tattoo.json`. Every field has a tooltip.
4. Press **Play**. Remove the entry (−): the star disappears at once. Add it back: it reappears.
   - Expected: no stutter while editing; each change is one bake.
5. Stop. In a project, copy `star.tattoo.json` into `Assets/Data/`, change `uvOffset` (e.g. `"y": 0.06` moves it up
   toward the eye) or `"rotationDeg": 30`, and add the copy's path to the list. Press Play.
   - Expected: the star is at the new place. Tattoo files are read again each time Play starts.
6. Set the Mannequin's **Skin Material** to a name the model does not have (e.g. `nothing`) and press Play.
   - Expected: no tattoo and no tint. The log warns that the material has no base colour texture to tattoo. Put
     `Ch06_body` back.

### Known limits

- Placement is in the model's UV layout, so a tattoo file fits one model (the star fits James). Moving it means
  editing the file's UVs; there is no tattoo placement tool in the editor yet.
- Tattoos use the first UV set only (the one the base colour texture uses).
