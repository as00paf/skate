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

## Controls and the pause menu

The keyboard plays the same in every control scheme: **W** pushes, **S** brakes, **A** and **D** steer, **Space** ollies and **J** flips (keys are named after the US layout: on AZERTY, **W** and **A** are the keys labelled **Z** and **Q**). On a gamepad, the pause menu (**Esc**) offers **Controls** (Flick-it, Feet or Buttons) and **Input** (Auto, Keyboard or Gamepad). Both rows appear only when the scene has a skater; the choice is saved and used the next time you play.

## Tuning

Select the skater and open the sections of **Skate State** in [Properties](properties.md): each value has a tooltip. Change values while playing to feel the difference, then stop and set them for good: changes made during Play are not kept.

## Your own score display

The engine has no skate HUD: your game shows tricks and scores its own way. When a trick lands, the engine publishes the `trick.completed` event with the trick's name, score and style.
