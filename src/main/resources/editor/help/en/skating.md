# Skating

Skating is built into the engine, like swimming. Every project can use it: you do not need the Skate template or a plugin. Its systems run only when the scene has a skater, so a game without skating pays nothing for it.

## Add a skater to your scene

The quickest way is the ready-made prefabs:

1. Open the [Asset Browser](asset_browser.md) and its **Prefabs** tab.
2. In the **Player** group, click **Skater**. A skater appears in the scene.
3. Click **Skateboard** to add a board next to it.
4. Press **F5** to play. Walk up to the board and press **E** (gamepad **Y**) to get on.

The Skater prefab already has everything it needs: a model, animations, physics, swimming, and the skate components.

## Make your own character skate

To make another character skate, select it in the [Scene Hierarchy](hierarchy.md) and use **Add Component** in [Properties](properties.md). The skate components are in the **Gameplay** group:

- **Skate State**: the riding state machine and its tuning (Push, Ride, Air, Grind, Manual, Bail, Tricks...);
- **Skate Combo**: links tricks into combos;
- **Skate Trick Input**: reads the trick stick and buttons.

The engine skates an object only when it has all three, plus **Player Controller**, **Input State**, **Ground State** and a **Rigid Body**. Missing one, the object does not skate and nothing breaks.

## Controls

On the board only a **gamepad** plays, with the controls of EA's Skate: **A** and **X** push with the left and the right foot, the left stick steers and **B** brakes. Pull the right stick back to crouch, then flick it: up for an ollie, up-right for a kickflip, up-left for a heelflip, along the rim to a side for a shove-it. Half back or half forward is a manual. In the air, hold **LT** or **RT** to grab the board with the left or the right hand, or both: the longer you hold, the more points, but let go before you land. For a goofy rider left and right swap on the right stick. On foot, in the menus and for the camera, the keyboard and the mouse work too.

A player with no gamepad can walk around. The Skate template shows a message when they step on the board. Change the buttons in **Key Bindings**, category Skate.

## Tuning

Select the skater and open the sections of **Skate State** in [Properties](properties.md): each value has a tooltip. Change values while playing to feel the difference, then stop and set them for good: changes made during Play are not kept.

## Your own score display

The engine has no skate HUD: your game shows tricks and scores its own way. When a trick lands, the engine publishes the `trick.completed` event with the trick's name, score and style.
