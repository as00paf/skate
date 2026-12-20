# IK Setup

**Inverse kinematics** (IK) bends an animated character's arms, legs, spine and head so they reach something in the scene: feet that stay on uneven ground, a head that follows a target, hands that grab a ledge. The animation still plays; IK corrects it on top.

## What it is

The **IK Setup** component holds a list of **chains**. Each chain moves a few bones of the character's skeleton:

- A **limb** chain bends an arm or a leg (upper bone, lower bone, end bone) so the hand or foot reaches its target.
- A **look** chain turns the head toward a target, up to a maximum angle.
- A **hips** chain moves the hips a short distance, so the limbs can reach further.
- A **chain** bends the bones between a start and an end bone, such as the spine.

A chain reaches for the object named in its **Target** (searched among the character's children first, then in the scene), or for a **goal** that gameplay or a script sets while it plays. A goal wins over the target while it is set.

The bones come from **humanoid slots** (Left Upper Leg, Head...), so the same chains fit any humanoid rig. For other rigs, pick the bone names from the skeleton.

## How to use it

1. Select a character that has a **Skeleton** and an **Animator**, then click **Add Component** in [Properties](properties.md) and add **IK Setup**.
2. The card offers what the character should do. Click **Feet on Ground**, **Look at Target** or **Hands on Object**: each adds its chains. Click more than one to combine them. Or pick a whole-body **Preset** (Humanoid walker, Skater, Parkour), which replaces the chains.
3. Open **Advanced**, open a chain, and click **Create target here**: it adds the target object as a child of the character, at the end of the chain. Move it in the scene.
4. Turn on **IK preview** to see the limbs follow their targets without pressing Play.
5. In **Advanced**, change each chain's weight (0 is off, 1 is full), its ramp time, and for a look chain the maximum angle.

**Chains not set up** lists the chains this rig cannot solve, for example because a bone is missing. Every change can be undone with **Ctrl+Z**.

## Related windows

- [Animator](animator.md): a state's IK weights set how much each chain applies in that state.
- [Properties](properties.md): where the IK Setup is edited.
