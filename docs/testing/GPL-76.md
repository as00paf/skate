# GPL-76: Nav Agent (GPL-74 slice 74b)

Objects can now walk to a destination over the scene's **Navigation**: the new **Nav Agent** component (Add
Component › Gameplay) finds the path, follows its corners, plans again as the destination moves (every Re-plan
Interval, or when it moves Re-plan Distance), and steers round other agents without leaving the walkable floor
(agents give way to a higher Avoidance Priority, and pass each other on the right).

- **Character** mode drives the object's own walking (Locomotion: animation, steps, slopes) through its Input State,
  whose **Source** must be **AI**. **Run** runs.
- **Kinematic** mode moves the object along the floor at **Speed**.
- **Follow Target** names an object to walk to (its position is the destination); scripts and the coming enemy AI
  set destinations directly.
- Read-only **Status** (Idle, Planning, Moving, Arrived, Unreachable, No navigation) and **Remaining Distance**.
- **Debug Draw** on a Nav Agent draws its body, path and chosen velocity; **Debug Draw** on Navigation outlines the
  walkable floor (green) and its steps (yellow) within 30 m of the camera, once baked (at Play).

The placed demo (an [AI] area in the Feature Showcase) is the TLG-a slice; until then the check below adds the
components to the Feature Showcase's Walker.

## Steps (Feature Showcase, until TLG-a places the demo)

1. Open **FeatureShowcase**. Create an empty object named Navigation at the **Gameplay** area's centre; add
   **Navigation**; set **Bake Size** to 30, 8, 30 and tick **Debug Draw**.
2. Select **[Gameplay] Walker (engine components only)**: set its **Input State › Source** to **AI**; add **Nav Agent**
   (Mode Character), set **Follow Target** to **[Combat] Sparring crate (G, H, V as the Walker)** (or any object
   within the baked box), and tick **Debug Draw**. Place the Navigation object so its 30 m box covers both.
3. Press **Play**.
   - Expected: green outlines on the floor round the camera, gaps round walls and props (the agent keeps its radius
     off them); yellow marks at steps. The Walker walks to the target along a light-blue path, round obstacles,
     and stops close to it; its Nav Agent's Status reads Moving, then Arrived.
4. Move the target object (in Play, with the gizmo).
   - Expected: within a second the Walker turns and follows; Remaining Distance changes.
5. Tick **Run**: it runs. Move the target inside a closed box or onto a high crate.
   - Expected: it walks to the nearest point it can reach; the path's end ring turns red and Status reads Unreachable.
6. Duplicate the Walker (Ctrl+D) before Play and give both the same target from opposite sides.
   - Expected: they do not walk through each other; with equal priorities each veers right.
7. Switch the editor language to French: Agent de navigation, with its fields translated.

## Headless checks

- `AvoidanceTest`: no neighbour keeps the preferred velocity; two agents head-on and four crossing at right angles
  never touch and arrive; a lower priority gives way while the higher keeps its line; time to collision; a candidate
  off the floor is never chosen.
- `NavAgentSystemTest` (fake world): reaches a goal round a wall; two agents pass head-on and in a 2.4 m doorway
  without touching, on the floor all along; Idle, No navigation, Unreachable for a walled-in goal, Idle after Stop;
  a Character agent drives its AI input in world axes toward its Follow Target and runs, and a player-controlled
  (Local) input is left alone; debug drawing of the floor and the agent.
- `NavAgentRampBulletTest`: with real Bullet physics, a Character walker bakes, then walks its path up a 14.5° ramp
  onto a platform 1.5 m up and stops there, driven only by its agent.
