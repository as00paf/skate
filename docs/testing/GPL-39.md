# GPL-39: board sockets and the skater's landing look

The feet following the sockets comes with ANI-44 (the deck lock reads them); until then the feet use the deck lock's
own spots, which are where the sockets sit by default.

## Steps

1. Open a Skate Game project (`MainScene`). In the Hierarchy, expand **Skateboard**.
   - Expected: besides **Skateboard Model** it has **front foot**, **back foot**, **nose grab** and **tail grab**,
     each with an **IK Target** component, drawn as coloured spheres on the deck in the viewport.
2. Select **Skater** and find its **IK Setup** component.
   - Expected: the preset shows **Custom**; the **Left foot** and **Right foot** chains are off; **Look** is on with the
     goal `landing`.
3. Press **Play**, get on the board and ride toward the street line (north), then ollie off the Euro-gap deck or over
   flat ground at speed.
   - Expected: in the air, the skater's head turns toward the spot ahead where it will land, and eases back once it
     lands. On foot, a jump does not turn the head.
