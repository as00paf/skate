# GPL-55: parkour vault (ANI-33 slice i5)

A character with the new **Traversal (Parkour)** component vaults waist-high boxes (0.45 to 1.2 m high, up to 1 m
deep, with ground behind them):

- **Jump near a box** (about 0.6 to 1 m from its face) vaults it, at any speed.
- **Running into a box** at the Auto Vault Speed (5 m/s) or faster vaults it with no button (Auto Vault, on by default).
  At a walk, nothing happens without a jump.
- During the vault the body follows an arc over the box: up past the near edge, over the top with 15 cm of foot
  clearance, then down behind it. The arc is fitted to each box (ANI-47 motion warping). The body is kinematic, so it
  never catches on the box. It lands on the ground behind the box and leaves at the speed it came in.
- Before starting, the whole arc is checked: if the body would pass through or land in anything else (a wall or post
  behind the box, the stairs), the vault is refused and the character just bumps into the box.

The component's inspector has the sensor's bands and the vault's tuning (EN/FR tooltips), plus a **Live State**
section while playing:
- **Move:** NONE or VAULT;
- **Ahead:** what the sensor sees;
- **Last Refusal:** NO_LANDING, WARP or BLOCKED.

There is no vault animation clip yet (slice i8 imports them): the body moves, and the pose stays the walker's. Hands
reach for the top only on a character with an IK Setup chain whose goal is `leftHand` / `rightHand`; the Walker has
none.

## Steps (Feature Showcase)

1. Open **FeatureShowcase** and go to the **Animation** area (Focus button). Find
   **[Animation] Vault box (run into it, or jump near it)**, an orange box 1 m high, 2.6 m in front of
   **[Gameplay] Walker (engine components only)** toward the stairs.
2. Select the Walker.
   - Expected: it has a **Traversal (Parkour)** component: Vault and Auto Vault ticked, Auto Vault Speed 5, and
     **Sensor Bands** and **Vault** sections, each field with a tooltip.
3. Press **Play**, select the Walker, and set its Input State **Source** to **Local**. Turn the view so the box is
   straight ahead of the Walker (the camera flies with WASD too).
4. **Auto vault.** Hold **Shift + W** to run straight at the box.
   - Expected: about a metre before the box the Walker rises over it, passes above the top, and lands on the far
     side, still running at the same speed. Traversal **Live State › Move** reads VAULT during the move, then NONE.
5. **Walk, then jump.** Walk back, then walk (W, no Shift) toward the box.
   - Expected: it stops against the box; no vault. **Ahead** reads VAULT when close.
   Step back a little and walk in again, pressing **Space** when it is about an arm's length from the box.
   - Expected: it vaults over at walking pace. Pressing Space far from the box is a normal jump.
6. **Auto Vault off.** Untick **Auto Vault** and run into the box.
   - Expected: no vault (it bumps). Space near the box still vaults. Tick it again.
7. **Blocked path.** Stop. Move the vault box 0.7 m toward the stairs (its Z position minus 0.7), so the landing would
   be in the stairs. Play, set Source to Local, and run at the box.
   - Expected: no vault. **Last Refusal** reads BLOCKED. Undo the move.
8. Stop.
   - Expected: everything is back where it started.
