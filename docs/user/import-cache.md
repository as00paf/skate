# The import cache (`.skate/cache/import`)

Models, textures and fonts are converted ("cooked") into engine formats before the game can use them: a `.glb` becomes
a `.skmodel`, a `.png` becomes the GPU-compressed `.ktx2` textures the Android build needs. Cooking takes time (about
10 ms per model file, and seconds per texture), so the editor and export keep what they cook in each project's
**import cache** and reuse it on the next open or export.

You never need to look inside the cache. It is safe to delete at any time: the engine cooks again what is missing.

## Where it lives

```
MyGame/
  MyGame.skateproject
  Assets/
  Scenes/
  .skate/
    cache/
      import/          <- the import cache
        index.json
        model/   <2 hex chars>/<key>.skmodel
        texture/ <2 hex chars>/<key>.ktx2, <key>.etc2.ktx2
        font/    <2 hex chars>/<key>.skfont
```

Each project has its own cache in its `.skate/` folder. New projects already list `.skate/` in their `.gitignore`:
never commit the cache, and never copy it from one machine to another by hand (it is rebuilt where it is missing).

## What is cached, and what is not

| Source files | Cached as | Used by |
|---|---|---|
| Models: `.obj`, `.fbx`, `.gltf`, `.glb`, `.dae` (with the animation clips inside them) | `.skmodel` | the editor, the `skate` CLI and MCP server, and export |
| Textures: `.png`, `.jpg`, `.jpeg`, `.tga`, `.bmp`, `.gif`, `.psd`, `.webp` | `.ktx2` (ASTC) and `.etc2.ktx2` (ETC2) | export only |
| Fonts | `.skfont` | export only |

Not cached:

- **Textures in the editor.** Desktop GPUs cannot use the compressed formats export makes, so the editor decodes
  each image from its source file, as before. Opening a project with many textures is not faster with a full cache.
- **Sounds, scripts, scenes, prefabs, materials and data files.** They are read as they are.
- **`.skanim` clips** and other files already in an engine format.

Your files are never changed: the cache only adds files under `.skate/cache/import`. The `.meta` file beside each asset
stays the place for its id and import settings.

## When an entry is used again

An entry is found by the **content** of the source file, the import settings that change the result (a model's
`scale` and `upAxis`, a texture's sRGB and mipmap settings) and the engine version of the importer. So:

- Editing a model (or a file it loads, such as an `.mtl` or a glTF `.bin`) or a texture, or changing one of those
  import settings, cooks it again the next time it is used.
- Renaming or moving a file, or changing settings that do not change the cooked bytes (a model's collision setting, a
  texture's filter or wrap), keeps the entry.
- Two identical files share one entry.
- After an engine update that changes how an asset kind is cooked, old entries are ignored, replaced as assets are
  used, and later deleted as unused.

The first open of a project with an empty cache takes as long as it did without a cache; the next opens skip the
model decoding. A second export after a small change skips the texture, model and font cooking it already did.

## Size limit

The cache holds at most **2 GiB per project** by default. When it grows past that, the entries used least recently are
deleted until it is back under 80 % of the limit (1.6 GiB). Entries that no asset of the project uses any more (the
source was deleted or edited) are deleted after 7 days without use.

Change the limit in **Settings > Editor Settings... > Import Cache** (0.25 to 100 GB). It is a setting of your computer, for
every project, and the `skate` command line and MCP server use it too. The check runs when a project opens and when you
change the limit.

## How to clear it

Clearing deletes every entry and the index. Nothing else in the project changes, and it cannot break the project: the
next open or export cooks what it needs again (so that one is slower).

- **Command line:** `skate cache clear <project>` (`<project>` is the folder, or its `.skateproject` file; `.` for the
  current folder). It prints what it deleted. `skate cache stats <project>` prints the cache's path, its entries and
  bytes per kind (`model`, `texture`, `font`) and the size limit, without changing anything.
- **MCP server (AI tools):** the `cache_clear` and `cache_stats` tools, or `skate op cache.clear <project>` and
  `skate op cache.stats <project>`.
- **Editor:** **Settings > Editor Settings... > Import Cache** shows the size of the open project's cache, with a **Clear
  import cache** button.
- **One asset only:** right-click a model, texture or font in the **Project** window and choose **Reimport**, or run
  `skate op asset.reimport <project> --path Assets/Models/tree.glb` (MCP tool `asset_reimport`). It deletes that asset's
  entry and reloads the asset where it is in use.
- **By hand:** close the editor, then delete the `.skate/cache/import` folder. This is always safe.

On Windows, a file the editor has open cannot be deleted: if `skate cache clear` reports "a file is in use", close the
editor and run it again.

## When to clear it

You rarely need to. Clear it when:

- **you need the disk space**, for example on a large project you no longer export often;
- **an imported model looks wrong after you fixed its source or its import settings** and Reimport did not help (for
  example, a source file restored with an old modification time);
- **you are sending the project folder to someone** without version control: delete `.skate/` in the copy to make it
  smaller (they rebuild their own cache, and your editor cameras and favorites stay with you);
- **you are measuring** how long a first open or a clean export takes.

You do not need to clear it after renaming or moving assets, after changing import settings, or after updating the
engine: the cache notices those changes itself.
