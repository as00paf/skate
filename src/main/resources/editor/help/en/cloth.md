# Cloth

**Cloth** makes flags, banners and clothes move with the wind and with the object they hang from.

## What it is

There are two ways to use it:

- A **garment**: an equipment item whose model is skinned to the wearer's bones, such as a jacket or a cape. A flag with a model of its own is made the same way: the model is skinned to a bone of its pole, and the pole wears it (see **[Nature] Flag** in the Feature Showcase). Its cloth settings are in its `.item.json` file. The part of the model below the **cut** (a bone and an offset) moves as cloth, the rest follows the bones.
- A **sheet**: the **Cloth** component on an object. It hangs from the object's top edge and draws itself, for a flag, a banner or a curtain without a model (see **[Nature] Banner** in the Feature Showcase).

Both are moved by the wind of the scene's **Environment** component and by their own speed.

## How to make a sheet

1. Select an object, click **Add Component** in [Properties](properties.md) and add **Cloth**.
2. Click the **Flag** or **Cape** preset, then set **Width** and **Height** in metres.
3. Turn on **Simulate in Editor** to see it move without pressing Play.
4. Tune **Drag**, **Wind Scale**, **Damping** and **Mass**. The other settings are under **Advanced**.

To give the sheet a colour or an image, add a **Mesh Renderer** to the object, leave its model empty and click **Override Material**. The top of the image is the edge the sheet hangs from. Both sides are lit; the image is mirrored on the back. The Mesh Renderer also sets whether the sheet casts a shadow.

To hang the sheet from another edge, such as a flag from a pole, turn the object: 90° on Z puts the pinned edge upright.

If you scale the object, click **Rebuild Cloth** so the cloth takes its new size.

## How to make a garment

1. Select the item's file in the [Project](project.md) window. In [Properties](properties.md), turn on **Skinned**, then **Simulated** under **Cloth**.
2. Click a preset: **Jacket**, **Shirt**, **Cape**, **Skirt** or **Flag**.
3. Move the cut with **Free Below Bone** and **Free Below Offset**, and set how far the hem may move with **Max Distance Bottom**.
4. Click **Check Cloth**. It builds the cloth and lists what is wrong, such as no vertices below the cut, or more bones than some phones can draw.
5. Click **Apply**. Characters wearing the item put it on again.

To watch it, select the character: **Worn Cloth**, under its **Equipment** component, has **Simulate in Editor** and **Rebuild Cloth** for each garment. This preview is not saved.

## What the viewport shows

While the object, or the character wearing the garment, is selected in edit mode:

| Colour | Meaning |
|---|---|
| Orange marks and line | Pinned particles: the edge the cloth hangs from, where a garment is cut |
| Blue marks | Free particles |
| White lines | The cloth's threads |
| Green circles | How far each particle may move from its rest place. Not drawn when it is more than a quarter of the cloth's size |
| Purple capsules | The body parts that push the cloth out |

## Related windows

- [Properties](properties.md): where cloth is edited.
- [Project](project.md): where the item files are.
