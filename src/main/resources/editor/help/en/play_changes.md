# Play Changes

Values you change in the Properties window while the game plays are normally lost when you stop, because Stop puts the scene back as it was before Play. This window lets you keep the ones you tuned.

## While playing

Change any field in the Properties window: a light's intensity, a script parameter such as `turnRate`, a vehicle's grip. The field's label turns to the accent colour, and its tooltip says it was edited during Play. Moving, turning or scaling an object there counts too. Only your own edits count: what the game's scripts and physics change while it runs is never listed.

## When you stop

If a field you edited ends with a value different from the scene's, the **Play Changes** window opens with one row per field: the object, the component, the field, the value from before Play and the value from Play.

For a position, a rotation or a scale, only the axes you changed are taken, with the value you gave them. A ball you moved sideways while it fell keeps the height it had before Play.

- **Keep** writes that row's Play value into the scene.
- **Discard** drops it; the scene keeps its value.
- **Keep All** writes every row left in the list, as one step.
- **Discard All**, or closing the window, drops what is left.

Each Keep is one step you can undo with Ctrl+Z, and marks the scene as unsaved. A script parameter is listed by its own name, so you can keep `drag` and discard `turnRate`. Objects the game created while playing have no row: they do not exist in the scene. Reset (going back to the start without stopping) forgets the edits made before it.

## Related windows

- [Properties](properties.md): where you edit fields, in Play too.
- [Game Viewport](game_viewport.md): Play, Pause, Stop and Reset.
- [Command History](command_history.md): each Keep is one entry you can undo.
