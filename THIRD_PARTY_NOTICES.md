# Third-party notices

Source code and assets vendored into this repository. Dependencies pulled by Gradle carry their own licences and are
not listed here.

## FastNoiseLite 1.1.1

- **Where:** `src/main/kotlin/com/pafoid/skate/engine/procedural/noise/FastNoiseLite.kt`, a Kotlin port of the Java
  version (upstream SHA-256 `e6d7e24cb18498c34c909abfd2cc7aa656872d294bda1dc1bcdb8638d6030d1f`) that gives the same
  output bit for bit (`FastNoiseLiteTest`).
- **Upstream:** https://github.com/Auburn/FastNoiseLite, tag `v1.1.1`.
- **Used by:** `engine/procedural` (`NoiseField`), for terrain and other procedural content (REN-28).
- **Licence:** MIT.

```
MIT License

Copyright(c) 2023 Jordan Peck (jordan.me2@gmail.com)
Copyright(c) 2023 Contributors

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files(the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and / or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions :

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Universal Animation Library 1 and 2 (Quaternius), parkour clips

- **Credit:** Parkour animations: Universal Animation Library by Quaternius (quaternius.com), CC0 1.0.
- **Author:** Quaternius (https://quaternius.com, https://www.patreon.com/quaternius).
- **Upstream:** the free "Standard" editions, downloaded 2026-12-07:
  - https://quaternius.itch.io/universal-animation-library, `Universal Animation Library[Standard].zip`
    (SHA-256 `cc73fc4e495b82958207316596317a3f40b9fa38065bde1027937452da537724`), file
    `Unreal-Godot/UAL1_Standard_RM.glb`;
  - https://quaternius.itch.io/universal-animation-library-2, `Universal Animation Library 2[Standard].zip`
    (SHA-256 `4008ea208a604773a2b2177d965f0f5d3195498b5bf838c3f5785d68e95f2a68`), file
    `Unreal-Godot/UAL2_Standard_RM.glb`.
- **Where:** `assets/Animations/Parkour/QuaterniusParkour.glb` (the mannequin and the clips ClimbUp_1m, Jump_Start,
  Jump_Loop, Jump_Land, Roll and Idle_Loop, built by `tools/scripts/quaternius_parkour.py`: bones renamed, root
  movement moved to the hips) and the `.skanim` clips retargeted from it in `assets/Animations/Parkour/` (ANI-48).
- **Used by:** the Feature Showcase's parkour clip characters and the parkour moves (ANI-33).
- **Licence:** CC0 1.0 Universal (public domain dedication), as stated in each zip's `License.txt`. No attribution
  is required; it is given above anyway.

```
License:
CC0 1.0 Universal (CC0 1.0)
Public Domain Dedication
https://creativecommons.org/publicdomain/zero/1.0/
```

## Universal Animation Library 1 (Quaternius), combat clips

- **Credit:** Combat animations: Universal Animation Library by Quaternius (quaternius.com), CC0 1.0.
- **Author:** Quaternius (https://quaternius.com, https://www.patreon.com/quaternius).
- **Upstream:** the free "Standard" edition, https://quaternius.itch.io/universal-animation-library,
  `Universal Animation Library[Standard].zip` (SHA-256
  `cc73fc4e495b82958207316596317a3f40b9fa38065bde1027937452da537724`, the same zip as the parkour clips above), file
  `Unreal-Godot/UAL1_Standard_RM.glb`, provided by the project owner on 2026-12-14.
- **Where:** `assets/Animations/Combat/QuaterniusCombat.glb` (the mannequin and the clips Pistol_Aim_Neutral,
  Pistol_Aim_Up, Pistol_Aim_Down, Pistol_Shoot, Punch_Cross, Hit_Chest and Death01, built by
  `tools/scripts/quaternius_combat.py`: bones renamed, root movement moved to the hips, rotation keys made relative
  to the rest pose) and the `combat_*.skanim` clips retargeted from it in `assets/Animations/Combat/` (ANI-57).
- **Used by:** the combat layers and the death state of `assets/Animations/humanoid.controller.json` (enemies,
  GPL-74).
- **Licence:** CC0 1.0 Universal (public domain dedication), as stated in the zip's `License.txt`. No attribution is
  required; it is given above anyway.

```
License:
CC0 1.0 Universal (CC0 1.0)
Public Domain Dedication
https://creativecommons.org/publicdomain/zero/1.0/
```

## Mixamo (Adobe), parkour and skate clips

- **Source:** Mixamo (https://www.mixamo.com), downloaded by the project owner on 2026-12-07 as "FBX Binary",
  "Without Skin": Vault, Vault2, Jump To Freehang, Hanging Idle, Free Hang Hop Left, Free Hang Hop Right, Freehang
  Climb, Braced Hang Hop Right, Braced Hang Drop, JumpDown, Quick Roll To Run, Rope Swinging, Run And Swing,
  GoodOllieBase, Skateboarding, Skateboarding_pushing, StepUp, Climbing Up Wall, Climbing Down Wall, Climbing Ladder,
  Sprint To Wall Climb.
- **Where:** only the authored clips derived from them: `assets/Animations/Parkour/Mixamo/*.skanim` and
  `assets/Animations/Skate/*.skanim` (ANI-51), built by `tools/scripts/mixamo_parkour.sh` and `MixamoParkourClips`.
  The downloaded FBX files are not in the repository.
- **Swim clips (ANI-52):** Swimming, Treading Water and Run To Dive, downloaded by the project owner on 2026-12-08 the
  same way, ship only as `assets/Animations/Swim/Mixamo/*.skanim`, built by `tools/scripts/mixamo_swim.sh` and
  `MixamoSwimClips`, for the swim states (GPL-29).
- **Used by:** the parkour moves (`TraversalComponent` states), the Feature Showcase, and the skater controller's
  `push` and `ollie` states.
- **Terms:** the Adobe General Terms of Use and the Mixamo FAQ. Characters and animations may be used royalty free
  in personal, commercial and non-profit projects (games included). The raw files may not be redistributed on their
  own (for example as an asset pack). This is why only the derived clips ship, never the downloads.
