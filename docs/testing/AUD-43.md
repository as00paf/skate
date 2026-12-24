# AUD-43: enemies are heard when they attack

Every `AttackComponent` attack (enemies, traps, the Walker) makes a sound where it starts and where it hits: a swing and
a punch for melee, a shot and an impact for ranged, a slam for area. They share the weapon sounds' voice limits. The
sounds are generated placeholders. **Attack Sound** and **Hit Sound** of the component replace them; `none` mutes one.

## A. Automated check

`tools/herdr/build.sh test --tests "com.pafoid.skate.templates.FpsArenaEnemySoundsTest" --tests "com.pafoid.skate.engine.audio.WeaponAudioTest"`

Expected: exit 0. The first test plays 20 s of the real FPS arena project: each melee and ranged attack and each hit
starts its sound at its point, and the voices stay within the weapon budget.

## B. FPS arena (speakers or headphones on)

Create a **new** project from the **FPS arena** template, open the **Arena** scene and press **Play**. Do not shoot.

1. Stand still and wait for the two red Rushers.
   - Expected: each blow is a short whoosh from the enemy's side, with a dull punch when it hits you.
2. Listen to the blue Shooter, which stays about 12 m away.
   - Expected: bursts of shots from its direction, with a soft thud when one hits you. Turn around: the shots move to
     the other ear.
3. If you die, press **R** and play on. Fight wave 2 or 3 with the rifle (**Q** switches weapon, hold the left button).
   - Expected: your own shots are all heard among the enemies' and nothing stutters.

## C. An enemy with its own sounds

1. Press **Stop**. In the Hierarchy open `Enemy_1_2` (the wave 1 Shooter) and select its only child.
2. In the Inspector, under **Attack**, type `engine:Sounds/Weapons/launcher_01.wav` in **Attack Sound** and `none` in
   **Hit Sound**, pressing Tab after each. Expected: no orange warning under either field.
3. Press **Play**. Expected: that enemy fires with a hollow thump and its hits are silent.
4. Stop and empty both fields. Expected: the built-in sounds are back on the next Play.

## D. Feature Showcase

Create a new project from the **Feature Showcase** template, open the **FeatureShowcase** scene and press **Play**. In
the legend at the top left, open **World** and click **Items**. Listen from the first seconds: the crates break.

- Expected: `[Combat] Hammer (melee)` whooshes every 1.5 s and knocks on its wooden crate until the crate breaks, then
  only whooshes. `[Combat] Mine (area)` thumps every 3 s. Both fade out when you go to another area.
- `[Combat] Turret (fire bolt at the Mannequin)` is silent: its **Attack Sound** and **Hit Sound** are `none`.
