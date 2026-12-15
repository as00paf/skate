# TLG-60: the Feature Showcase AI area (GPL-74 slice)

What changed:

- New **Feature Showcase** projects have an **AI** area. Its pad is between Fog and Destruction, east of the
  Animation area, where the Walker stands.
- **The level:**
  - `[AI] Navigation (select me: Bake)` holds a Navigation with **Debug Draw** on.
  - `[AI] Wall` is a wall the guard walks round.
  - `[AI] Pen west`, `east`, `north` and `south` are 1 m fences round a closed pen.
- **The enemies:** three characters built like the Walker. Each has a Character Body, Locomotion, a Nav Agent in
  Character mode, and an Input State whose source is **AI**.
  - **`[AI] Patrol guard (Shooter)`** (blue skin) is an Enemy AI with Shooter tuning:
    - it keeps 6 m away, strafes, and flees under 25 % health;
    - it sees 8 m;
    - it walks `[AI] Guard route` (four child points) round the wall;
    - it fires `[AI] Guard pistol` slowly: 2 damage every 1.5 s.
  - **`[AI] Rusher (in its pen)`** (red skin) is an Enemy AI with melee fists. It never flees, sees 10 m, and cannot
    leave its pen.
  - **`[AI] Follower (Nav Agent: follows the Walker)`** (green skin) has no AI: its Nav Agent's target is the Walker.
- **The Walker** now has a **Health** component (200), so the enemies treat it as a target.
- **The legend and map:** a new **AI** button and a map label, in English and French.
- **No `.nav` file ships with the template.** The grid bakes when Play starts. **Bake** in the inspector saves one.
  The bake covers every static collider in the scene, so a saved grid would go stale as soon as any area changed.
- Only new showcase projects get these changes.

## What the agent checked headlessly

`FeatureShowcaseAiTest` writes the showcase as a new project does, reads the scene back from disk, and checks:

- the pad does not overlap another area;
- every object above is there, with the components and settings listed;
- the legend strings exist in both languages.

It then plays the floor, the AI area and the Walker on Bullet, with the engine's navigation, AI, combat and character
systems. The Walker stands just west of the pad, behind the guard at the start. The test checks that:

- Play baked the grid;
- the wall blocks it, and a path goes round the wall's end;
- the pen is walkable inside, with no full path out;
- the guard moves, then **spots the Walker** (its target, seen);
- the Rusher never leaves its pen.

`ShowcaseCoverageTest` now requires Navigation, Nav Agent and Enemy AI in the showcase.

The steps below need the editor and were **not run by the agent**.

## Steps

1. Run `.\gradlew.bat run` and use **File > New Project** with the **Feature Showcase** template. Open the
   `FeatureShowcase` scene.
   - Expected: the Outliner has `[AI] Area`, `[AI] Navigation (select me: Bake)`, `[AI] Wall`, the four `[AI] Pen`
     fences, `[AI] Guard route` (with 4 children), `[AI] Patrol guard (Shooter)`, `[AI] Rusher (in its pen)` and
     `[AI] Follower (Nav Agent: follows the Walker)`.
2. Select `[AI] Navigation (select me: Bake)`.
   - Expected: the Navigation inspector's state reads **Not baked**.
3. Click **Bake**.
   - Expected: a progress bar shows, then the state reads **Baked**, with a cell count above zero. A `.nav` asset is
     saved beside the scene, and **Baked Navigation** names it.
4. Turn on the viewport toolbar's **navigation overlay**.
   - Expected: the walkable floor is drawn round the wall and inside the pen. There is a gap along the wall and the
     fences.
5. Press **Play** and click **AI** in the legend.
   - Expected: the camera flies to the pad.
   - Expected: the blue guard walks its route round the wall. Its sight cone, hearing circle and route are drawn, the
     cone green.
   - Expected: the red Rusher stands in its pen.
   - Expected: the green follower walks to the pad's west edge, the closest it can get to the Walker, and waits.
   - Expected: nobody shoots, because the Walker is out of sight.
6. Click **Animation** in the legend, then press **T**: it takes control of the character nearest the view, the
   Walker, and switches to `[Gameplay] Walker camera`.
7. Walk east, round the sparring crate, out of the Animation area onto the AI pad.
   - Expected: the follower comes to meet you and trails you, stopping about 1.5 m away.
   - Expected: when you come within about 8 m in front of the guard, its cone turns red. It turns to you, then
     chases and shoots now and then (2 damage a shot; watch the Walker's **Health** in the inspector).
   - Expected: the guard keeps some distance and strafes.
   - Expected: the Rusher runs at you and presses against its fence. It never gets out.
8. Fight back: **G** (melee), **H** (shot) and **V** (blast) on the guard.
   - Expected: below about 15 health, the guard runs away for a few seconds, then comes back.
   - Expected: at 0 health it goes limp (ragdoll), and it is removed about 5 s later.
9. Walk out of sight (behind the wall, or back west more than 8 m).
   - Expected: the guard goes to where it last saw you, looks around, then goes back to its route.
10. Stop Play.
   - Expected: every enemy is back at its start, and the Walker's health is 200 again.

Known limits:

- The enemies do not aim, flinch or play the death clip. They walk, run and go limp only, because the engine's AI does
  not set ANI-57's combat parameters yet. A request has gone to Gameplay.
- The enemies hold no weapon model. The shot is a ray from the pistol's height.
