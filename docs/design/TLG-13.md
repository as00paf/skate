# TLG-13: Parkour, FPS and car-racing demo projects

Status: **approved** 2026-12-08 (split: lead; Q2-Q4: human). See §7.

## 1. Where it stands

- **Parkour: done.** TLG-41 (`19b431791`) added `ParkourTemplate`. It is in `TemplateRegistry` and is created, opened and run headless by `ProjectManagerCreateTest` and `CreateTemplatesTest`.
- **FPS and car racing:** not started. The task says "split into one task per demo when it starts". This note proposes the split and what each demo needs.

## 2. Proposed split (the lead files these)

| Task | Demo | Template id |
|---|---|---|
| TLG-13a | **Firing range**: a first-person shooter demo | `fps` |
| TLG-13b | **Time trial**: a car-racing demo on `RaycastVehicleSolver` (Bullet/Simple) or Jolt | `racing` |

Each task:
- adds a `ProjectTemplate` in `templates/`, a registry entry, an icon/tone, EN/FR strings and a `.kts` script resource, like Parkour;
- extends `TemplateRegistryTest`, `ProjectManagerCreateTest` (automatic, from the registry) and `CreateTemplatesTest`, so the project is created, validated and run headless;
- adds a template test that checks the scene and the script logic;
- updates `docs/samples.md` and adds `docs/testing/TLG-13a.md` / `TLG-13b.md`.

Done when, per task: the demo is selectable in New Project, plays in the editor and exports.

## 3. TLG-13a, firing range (FPS)

What the engine already has (public features only):

- `FirstPersonCameraComponent` (GPL-22): the camera at eye height on a target object.
- `PlayerController` + `LocomotionComponent` + `RigidBody3D`: a walking player, as in Parkour.
- `AttackComponent(kind = RANGED, actionId, range, damage, cooldown)` + `CombatSystem` (GPL-28): a ray from the object's position and forward. The first hit is damaged, and a wall stops it.
- `HealthComponent` + `HealthSystem`; `DestructibleComponent` + `DestructionSystem`: targets that break.
- Game UI (`UICanvasComponent`, `UITextComponent`): a crosshair, score and timer.

Proposed scene: a walled range, with rows of targets at 10, 20 and 40 m.
- Some targets are static `Destructible` boxes. Others are "pop-up" targets that a script raises and lowers on a timer.
- Clearing every target stops the clock. R restarts. A script (`range.kts`) only times the run, keeps the score and drives the pop-ups.

Gaps (not in my domain; see the questions):

1. **No mouse look.** The first-person camera follows the target's yaw with a fixed `pitch`. Turning is the controller's keyboard or stick turn, and there is no aim up or down. The ranged attack fires along the object's horizontal forward, at `height`. Without mouse look, the targets must all stand at shot height, and aiming means turning the whole body.
2. **No enemy AI or navigation.** There is no navigation agent or AI component, so targets cannot hunt the player. A firing range or time-attack works without AI; an "arena with enemies" does not.
3. **No weapon viewmodel.** I could parent a box "gun" under the camera object. A real model, muzzle flash or recoil would need assets and animation.

## 4. TLG-13b, time trial (car racing)

What the engine already has:

- `VehicleComponent` (PHY-19c): engine, gearbox, differentials and tyre curves. It is simulated by `RaycastVehicleSolver` on Bullet/Simple and natively on Jolt.
- Script `ScriptVehicle`: `throttle`, `steering`, `brake`, `speed`, `forward`, `groundedWheels`.
- `FollowCameraComponent` for a chase camera.
- An input context ("vehicle") for the driving bindings.

Proposed scene: a flat closed circuit, about 300 m, built from box kerbs and walls, with checkpoint gates and a start/finish line.
- `race.kts` maps the inputs to the vehicle (W/S or triggers for throttle and brake, A/D or the stick for steering).
- It checks the gates in order, by each gate's position and width, so no trigger events are needed.
- It counts 3 laps, shows the lap and best times, and resets the car to the last gate on R or when it flips.

Gaps:

1. **No wheel visuals.** No system places wheel meshes from `VehicleComponent.wheelStates`: steer angle, compression and spin. `ScriptVehicle` does not expose per-wheel state, so a script cannot do it either. Without this, the car is a chassis box with static wheel blocks.
2. **No hand brake in `ScriptVehicle`.** The component has a `handBrake` field, but the script facade does not expose it. This is a minor gap; the demo can do without hand-brake drifts.
3. **No AI opponents.** This has the same cause as FPS gap 2. The demo is a solo time trial, with a "ghost" of the best lap being a possible later addition.

## 5. Questions for the human

1. **Split.** Should TLG-13 be split into TLG-13a (FPS firing range) and TLG-13b (car time trial), with TLG-13 closed now that Parkour is done?
   - *Recommended:* yes.
   - Alternative: keep one task.
2. **FPS aim.**
   - *Recommended:* ask GPL for mouse/stick look on `FirstPersonCameraComponent`, with an aim pitch the ranged attack uses, and block TLG-13a on it.
   - Alternative: ship now with body turning only and all targets at shot height.
3. **FPS scope.**
   - *Recommended:* a firing range with static and scripted pop-up targets, so no AI is needed.
   - Alternative: an arena with enemies, which waits for an AI/navigation task.
4. **Car wheels.**
   - *Recommended:* ask PHY for a wheel-visual sync: wheel child objects follow `wheelStates` for steer, suspension and spin. Also expose `handBrake` and per-wheel state on `ScriptVehicle`. Block TLG-13b's visuals on it, and build the rest in parallel.
   - Alternative: ship with fixed wheel blocks.

## 6. Cross-domain requests, if approved as recommended

- **GPL:** mouse/stick look for `FirstPersonCameraComponent`, and an aim pitch for `AttackComponent` RANGED rays.
- **PHY:** a wheel-visual sync from `VehicleComponent.wheelStates`, plus `handBrake` and per-wheel state on `ScriptVehicle`.

## 7. Decisions (2026-12-08)

1. **Split (lead):** approved. The FPS demo is TLG-13a. The racing demo is TLG-57 (TLG-13b) and its wheels are TLG-58.
2. **FPS aim (human):** mouse look first. GPL-73 adds mouse and stick look to the first-person camera; TLG-13a waits for it.
3. **FPS scope (human):** an **arena with enemies**, not a firing range. The AI and navigation design, GPL-74, comes first. §3's firing range is superseded.
4. **Car wheels (human):** wheel visuals. PHY-61 adds the wheel visual sync and TLG-58 wires it into the racing demo. TLG-57 ships first with fixed wheel blocks and no hand brake.
