# Ragdoll

A **ragdoll** turns a character into physics bodies joined at its bones, so it falls, tumbles and slumps like a body instead of playing an animation.

## What it is

The **Ragdoll** component needs a **Skeleton** on the same object. While the game plays, the character stays animated until it goes limp:

- after **Ragdoll After (s)** seconds of Play, when that is zero or more;
- or when a script calls `goLimp()` (physics drives the bones), `power()` (limp, with joint motors pulling toward the animation pose) or `recover()` (back to the animation).

With no profile, the ragdoll is **automatic**: its bodies and joints are built from the skeleton when Play starts. A **profile** lists each body (its bone, shape and size) and each joint (its limits), so you can tune them.

## How to use it

1. Select a character with a **Skeleton**, click **Add Component** in [Properties](properties.md) and add **Ragdoll**. It already works, automatic.
2. To tune it, click **Start from Skeleton** on the card: the automatic layout becomes the profile, ready to edit. Or pick a `.ragdoll.json` **Profile Asset** from the Data folder.
3. Set **Total Mass** (kg) and **Motor Strength** (how hard a powered ragdoll pulls toward its pose).
4. Open **Advanced > Bodies and Joints** to change each body and joint.
5. Click **Save Profile** to write the profile to a `.ragdoll.json` file other characters can use. **Automatic** goes back to the automatic layout.

Every change can be undone with **Ctrl+Z**.

## Related windows

- [Properties](properties.md): where the Ragdoll is edited.
