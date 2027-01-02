# ANI-97: moves start on the nearest foot, and the head turns no faster than a neck can

## Steps

1. Create a project from the **Parkour** template. Press **Play**, then **H** to hide the instructions.
2. Turn the camera so that you see him from the side. Hold **W** and **Left Shift** to run.
3. Run up a wall three or four times, each time from another distance. Expected: he steps onto it with the foot that is in
   front. His legs do not cross over on the way.
4. Watch his head at the end of a wall run and of a vault. Expected: it comes up smoothly and never turns round in one frame.

## Picture

Into and out of the same wall run. ![Wall run](ANI-97/wall-run.jpg)

## What changed

- A slide, vault, wall run or step up is played mirrored when that takes his feet less far. Any motion can ask for this with
  `eitherFoot`.
- A head that looks at something turns at most 4° a frame away from its animation, and slows down before it arrives.
- He no longer looks at a landing or an obstacle less than 1 m in front of him.
- Foot IK leaves his feet to the clip during a step up.

## Measured

Bullet, 60 frames per second, each move from eight parts of the stride (the slide from 16 now). Feet: the longest way a foot
goes, seen from the body, from the last frame before the move to 12 frames in.

| Move | Feet before | Feet now | Target | Head before | Head now | Target |
|---|---|---|---|---|---|---|
| Wall run | 86 cm | 36 cm | 60 cm | 128° | 5° | 10° |
| Slide | 128 cm | **78 cm** | 60 cm | 53° | 5° | 10° |
| Vault | 133 cm | **106 cm** | 60 cm | 134° | 10° | 10° |

The slide and the vault stay over 60 cm. In those 12 frames the clip itself moves his feet that much: the vault plays at about
three times its speed. Ledge, ladder, swing, bars and low steps are at 7° or less. The worst pop of a step up at a walk fell from
54 to 25 cm.

Choosing the foot costs about 0.1 ms, once at the start of a move.
