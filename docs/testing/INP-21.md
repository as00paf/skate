# INP-21: the press that switches device counts; pads read through the gamepad mapping

What changed:

- With **Input: Auto**, the press that switches from keyboard to gamepad (or back) now does its action. Before, the
  game switched device but ignored that first press, so you had to press again.
- A key you keep holding while you use the pad is not a new press when you come back to the keyboard.
- Gamepads are read through GLFW's gamepad mapping, so a non-Xbox pad (PlayStation, Switch Pro, generic) gets the
  same button and stick layout as an Xbox pad: A/Cross bottom, B/Circle right, sticks and triggers in their usual
  place. Xbox pads behave as before.

You need a gamepad. A second, non-Xbox pad (DualShock/DualSense, Switch Pro) is useful for the last part.

## First press on the other device

1. Create a new project and open **MainScene**, press Play (default control scheme). In the pause menu (**Esc**), set **Input: Auto**, close it.
2. Walk with **W A S D** for a moment so the keyboard is the active device.
3. Walk to the board and press **Y** on the pad once, without touching anything else first: you get on the board on
   that single press (the hint switches to gamepad buttons).
4. Push with **LT** for a second, release it, then press **Space** once: you ollie on that single press (the hint
   switches to keyboard keys).
5. Press **A** on the pad once while rolling: you ollie on that press.

## A held key is not a new press

1. **Input: Auto**, on the board, rolling. Hold **Shift** (push) on the keyboard.
2. Still holding Shift, move the left stick on the pad: the pad takes over (hint shows gamepad).
3. Keep holding Shift and press **W** on the keyboard: the keyboard takes over, and you keep pushing; no extra
   push or trick fires from the switch itself.

## Pad layout (any pad)

Do this with the Xbox pad, then again with the non-Xbox pad if you have one.

1. With the pad connected, turn on **Settings → Show Gamepad Overlay** and look at the Game view. Press the four face
   buttons: the bottom, right, left and top buttons light A, B, X, Y in the overlay, in those places. Move each
   stick: the matching stick dot moves the same way.
2. Play MainScene with **Input: Gamepad**. Press **B / Circle** to open the pause menu; the **D-pad** up and down move
   the selection, **A / Cross** picks, **B / Circle** closes it.
3. With the default control scheme, get on the board with the top button (**Y / Triangle**), hold **LT / L2** to push, ollie with the bottom button
   (**A / Cross**).
