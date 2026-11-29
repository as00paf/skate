# GPL-40f: character animation as a component (human test)

The skater's and walkers' animation requests now go through a `CharacterAnimationComponent` and one
`CharacterAnimationSystem`. Nothing should look different.

**Use a new project** (or delete and respawn the Skater): a Skater saved before this change has no
CharacterAnimationComponent; it still animates, but with the controller's own fade times.

## MainScene (skate)

1. Press Play and walk: idle, walk and run animations as before.
2. Get on the board, push, ride, ollie, grind the ledge, manual, bail: the same animations and fades as before.
3. Get off and walk again: the on-foot animations come back at once (no riding pose left over).

## Inspector

1. Select the Skater: a new **CharacterAnimationComponent** with **Blend Times** (`push`, `land`... in seconds).
2. While playing, its **Runtime** section shows the state, the clip requested and the parameters written this frame
   (`speed`, `airTime`, `turn`...), live.
3. Set **Blend Times → push** to `1.0`, Play, ride and push: the change into the push pose fades over one second.
   Save and reload the scene: the value comes back.

## Animator window

1. Open the skater's controller with the Skater as preview: **Written by the character** still lists `speed`,
   `verticalSpeed`, `airTime`, `landImpact`, `manualBalance` and `turn`.
