# Placement

The Placement window lays out many objects at once: a row of gates, a fence along a road, rocks on a slope. Open it from **View > Windows > Scene > Placement**, or right-click the viewport and choose **Placement Tools...**. Every button works on the selected objects and is **one step you can undo** with Ctrl+Z.

## Duplicate with offset

You do not need this window for a simple row. Select an object and press **Ctrl+D**: the copy appears 1 m to the side. Move or turn the copy where the next one should be, then press **Ctrl+D** again: each new copy goes the same step further. Keep pressing Ctrl+D to continue the row.

## Array

Makes many copies in one go, with their children and components.

1. Select one or more objects.
2. Set **Copies** (how many), **Offset** (the distance from one copy to the next, in metres), **Rotation step** (degrees each copy turns) and **Scale step** (1 keeps the size; 0.9 makes each copy 10% smaller).
3. Click **Make Array**. The originals and the copies end selected, ready for Drop to Surface.

## Drop to Surface

Click **Drop Selection to Surface**, or right-click the viewport and choose **Drop to Surface**. Each selected object moves straight down until its bottom rests on the first mesh, box collider or terrain under it; an object sunk into the ground moves up. Its rotation is kept, so gates stay upright on a slope. An object with nothing under it stays where it is, and the Console says which.

## Align Along Path

Spreads objects at equal distances along a path.

1. Select 2 or more objects that mark the path (empties work well), in path order: click the first, then **Ctrl+click** the others.
2. Click **Set Path from Selection**. The window shows how many points the path has.
3. Select the objects to place, in order, and click **Align Selection Along Path**. The first goes on the first point and the last on the last point.
4. With **Face along path** on, each object turns around Y so its front (local +Z) follows the path.

## Related windows

- [Scene Hierarchy](hierarchy.md): select objects in order with Ctrl+click.
- [Game Viewport](game_viewport.md): the right-click menu has Drop to Surface.
- [Command History](command_history.md): each placement is one entry you can undo.
