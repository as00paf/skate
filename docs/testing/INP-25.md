# INP-25: AI input source (GPL-74 enemy AI, input slice)

What changed:

- An **Input State** can have the source **AI**. An enemy brain or nav agent (GPL-74, coming next) drives the character
  through it, and the input sampler never overwrites it. The AI's move is in world axes, so the character walks the same
  way wherever the camera looks.
- **Take Control** has a new **When Released** setting: the source the character gets when you give control back
  during Play. **None** (the default) keeps today's behaviour: the character gets back the source it had before. Stop
  always restores that one.
- Combos now show translated source names: Local, None, Network, AI (French: Local, Aucune, Réseau, IA).

There are no enemies yet (GPL-74b/c), so a character set to AI stands still. The steps check the editor side and the
hand-over. The world-axes walk is covered by `LocomotionSystemTest.AiWalker_WorldAxesMove_WalksTheSameWayWhateverTheCamera`.

## Inspector

1. Open the **Feature Showcase** and select **[Gameplay] Walker (engine components only)** in the Hierarchy.
2. **Input State** › **Source** shows **None**. Open the combo: it lists **Local**, **None**, **Network** and **AI**.
   Hover **Source**: the tooltip now also explains AI.
3. **Take Control** has a new row, **When Released**, showing **None**. It lists the same four sources. Hover it for
   its tooltip.
4. Switch the editor to French (Settings › Language): the same rows read **Source** (Aucune, Réseau, IA...) and
   **Au relâchement**. Switch back.

## Hand a character over to its AI

1. On the Walker, set **Take Control › When Released** to **AI**.
2. Press **Play**. Move the free camera near the Walker and press **T**: the follow camera takes over and **WASD**
   walks the Walker.
3. Hold **W** so the Walker walks, and press **T** while still holding W. The free camera comes back and the Walker
   **stops**: the key you were holding does not keep it walking. With the Walker selected, the **Input State** live
   values show no movement and its **Source** reads **AI**.
4. Press **T** near it again: you walk it as before. Press **Stop**: the Walker's **Source** is back to **None**.
5. Put **When Released** back to **None**, Play, take and release the Walker: its source goes back to **None**, as
   before this change.
