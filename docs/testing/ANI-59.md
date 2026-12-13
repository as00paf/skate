# ANI-59: the skater's feet no longer stretch

The feet looked stretched because foot IK pulled the legs straight after goals they could not reach. The bones
themselves never changed length; a headless test on the real James rig measured them exactly. There were two causes:

- **Riding: the feet trailed the board.** The deck lock sets each foot's goal (the board's foot socket) after the
  frame's animation, and the next frame solves it. The goal was a world position, and by then the rider and board had
  moved on. Each foot was put a frame behind its socket, 10 cm at 6 m/s and more the faster you ride, and the legs
  reached back after it. The goals are now kept relative to the rider (its model space), so they ride along with the
  board. The push foot planted on the ground still stays put in the world.
- **Pushing and stairs: the legs locked straight.** When a goal was past the leg's length, such as the push spot
  beside the board or a tread lower than the hips can drop on the way down stairs, the IK snapped the leg fully
  straight and dragged the foot toward the goal. The leg IK now has a soft reach: near full length it eases off and
  stops with the knee slightly bent. A goal too far away now leaves the foot a little short of it instead of locking
  the knee. A clip that has its own leg straight still plays as authored.

## Steps

1. Create a project from the Skate game template (or open one) and open **MainScene**. To see where the stairs are,
   click **Flat_Stairs3** (three steps) in the Hierarchy and press **F** in the viewport, then do the same for
   **Street_Stairs5** (five steps).
2. Select the **Skater** and, in **Foot IK**, turn on **Debug View** (it draws each solved leg as two white lines).
   Press **Play**.
3. Stand still for a second, then walk around the flat ground (W).
   - Check: the knees keep a natural bend and the feet sit on the ground. No leg snaps straight and no foot stretches
     out.
4. Walk to **Flat_Stairs3** and walk slowly down the steps, then up.
   - Check: going down, the leading foot reaches for the lower step with the knee still slightly bent. It does not
     lock straight and the foot keeps its shape. Going up, the feet land on the steps.
5. Get on the board (**E**) and push off (hold W). Keep pushing for a few strides.
   - Check: the back foot steps down beside the board and back up with a bent knee. If it cannot reach the ground, it
     stops a little short rather than stretching the leg.
   - Check: the front foot stays on the board's front foot spot.
6. Ride fast (keep pushing until you roll quickly) and carve left and right.
   - Check: both feet stay on the board, on their spots. They do not trail behind it and the legs do not stretch
     back, even at top speed.
7. Ride off the top of **Street_Stairs5** and land.
   - Check: the feet stay on the board through the drop and the landing.

Automated checks (headless, no window): `SkaterFootIkBoneLengthTest` (real James rig and clips: walk, skate, push and
stairs down keep thigh, shin and foot lengths within 1 mm; IK never pulls a leg straight; riding at 6 m/s, the feet
are within 2 cm of this frame's sockets) and `MainSceneFootIkPoseTest` (MainScene from disk with the real model,
clips and controller on Bullet physics: walk, mount and push with the same leg checks). Without the fix they fail at
"0.100 m" behind the socket and "1.0000 of its reach".

Known limits:

- **Feet short of far goals:** when a goal is truly out of reach (a step down deeper than the hip drop allows, a push
  spot far beside the board), the foot now stops a few centimetres short of it instead of reaching it with a locked
  leg. Raising **Foot IK › Max Hip Drop** lets the hips follow further down stairs.
- **The planted push foot** is placed from the rider's motion of the last frame. A sudden change of speed in one
  frame can move it by a centimetre or two for that frame.
