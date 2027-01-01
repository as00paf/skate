# Surface sounds

Footsteps, wheels and landings play the sounds of the surface under them: the **Surface** of the mesh's material, or of
the terrain layer. What moves decides which sounds of that surface are heard:

| Who | Sounds |
|---|---|
| A character on foot | `footstep` (3 files), `land` (2 files) |
| A skateboard | `roll`, `slide`, `grind` (1 looping file each), `land` |
| A vehicle | `tyre`, `skid` (1 looping file each) |

A vehicle never plays `roll` or `slide`, so silencing those does not quieten it.

## Replace or silence one file

Put your file at the engine's path, under the project's `Assets`, with the same name:
`Assets/Sounds/Surfaces/snow/tyre_01.wav` is heard instead of `engine:Sounds/Surfaces/snow/tyre_01.wav`, in the editor and
in the exported game. A silent file silences it. This works for every `engine:Sounds/...` file.

A new project has copies of the engine's sounds unless you chose not to copy them. Sounds added to the engine after the
project was made are not among those copies, and are heard until you add a file for them.

## Replace or silence a whole kind

Save a surface file (`.sksurface`) with the built-in surface's id. It changes that surface in this project only:

```
skate op asset.saveSurface <project> --id snow --fields '{"sounds": {"tyre": ["Assets/Sounds/hiss.wav"], "skid": []}}'
```

- Any number of files: one is picked each time. A looping sound plays the first one.
- `[]` is silent. A kind you leave out keeps its sounds.

## Create a surface

- **In the editor**: Asset Browser › Sounds, right-click the empty space, **New Surface**. The file opens in the
  Properties window, with its grip and sounds. An emptied sound field is silent. Rename `id` and press Apply.
- **With the CLI, or the MCP tool `asset_saveSurface`**: give a new id, and the surface to start from as `base`.

```
skate op asset.saveSurface <project> --id moon_dust --fields '{"base": "sand", "friction": 0.4, "sounds": {"roll": []}}'
```

The file is `Assets/Data/Surfaces/moon_dust.sksurface`. Choose the surface in a material or a terrain layer, or name it in
a **Surface Zone**. Run the operation again to change only the fields you give; `null` takes one out of the file. All
fields are listed under `asset.saveSurface` in [the CLI reference](../cli.md).
