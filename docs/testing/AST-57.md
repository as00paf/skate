# AST-57: `.sksurface` project assets

## Nothing to test by hand yet

A project's `.sksurface` files are loaded into `ProjectSurfaces.current`, but `SurfaceTypes` doesn't read it yet.
That change is REN's: `find`, `get` and `ALL` must check the project surfaces first. Until it lands, a
`.sksurface` changes nothing in the editor or the game.

`ProjectSurfacesTest` covers the behaviour headlessly:

- **Overrides:** a `.sksurface` with a built-in id changes only the fields it sets.
- **New surfaces:** an id that is not built in starts from its `base`, or from concrete without one.
- **Bad files:** an invalid id, an unknown base, an out-of-range value, a bad colour, a newer version or malformed
  JSON makes the file count as failed and be skipped, with a reason.
- **Duplicate ids:** when two files define the same id, the first by path wins.
- **Editor hot reload:** added, changed and removed files reload once the folder is stable for two checks.
- **Closing the project** drops its surfaces.
- **Export:** every `.sksurface` is packed, and the exported game loads them from the pack.

## File format (for the hand test once REN's hook lands)

Put a file anywhere under `Assets/`, for example `Assets/Data/Surfaces/sand.sksurface`:

```json
{ "id": "sand", "friction": 0.4 }
```

Fields left out come from the built-in with the same id, or from `"base": "<built-in id>"`. `trailRecoverySeconds`
below 0 keeps trails until reset, and `debugColor` is `#RRGGBB`.
