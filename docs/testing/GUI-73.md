# GUI-73: the left stick leaves the HUD's buttons alone while no menu is open

While you play, the left stick only moves the player or the camera. The D-pad still moves the highlight over the
buttons on the screen. In a menu (a modal canvas) the stick and the D-pad both move it. Pushing the stick up in a menu
now goes up: before, up and down fired together and cancelled out. You need a gamepad.

## Steps

1. Create a new project from the **Feature Showcase** template and press Play. Fly with the left stick in every
   direction for a few seconds: no button on the screen gets the yellow outline.
2. Press the D-pad: a button gets the outline, and the D-pad moves it to the others. Fly with the left stick again: the
   outline stays where it is.
3. Press **Start**: in the pause menu the left stick moves the highlight one button up or down per push, and so does
   the D-pad. Close the menu.
4. Create a new project from the **Falling Blocks** template and press Play. On the title screen, the left stick moves the
   highlight between PLAY, TOUCH CONTROLS and QUIT, and so does the D-pad.
5. Play until the pieces reach the top. On the game-over screen, the left stick moves the highlight between PLAY AGAIN
   and MAIN MENU.

## Run by the agent

- `UiStickNavigationTest`: a simulated gamepad through the default bindings, over two buttons. The stick held for a
  second moves nothing without a modal canvas, and the D-pad works meanwhile; both move the highlight in a modal one.

Not run by the agent: the steps above with a real gamepad.
