# AST-72: cooked models and animations (`.skmodel`)

TLG-12 §6 slice 7. At export, Assimp reads every model and animation file once and the pack stores the result beside
the source as `<file>.skmodel`. The game reads that with pure Kotlin on every platform; Assimp is only a fallback for a
pack without cooked entries (packs from before AST-72).

## Pipeline

- `AssimpModelReader` (CPU only) turns an Assimp scene into `ModelData`: parts, materials (texture references as
  written: a path or `*N`), skeleton, embedded images. The `.meta` root transform is applied, as before.
- `ModelBuilder` turns `ModelData` into a `3dModel` (textures, VAOs, bones). The editor's Assimp path and the cooked
  path share it, so they build the same model.
- `ModelCooker.cook(file)` = `AssimpLoader.readFile` + `AnimationLoader.loadAnimations`, encoded by
  `CookedModelFormat`. `AssetsPacker` cooks each packed `obj/fbx/gltf/glb/dae`; a file that fails to cook is logged
  and packed as before.
- In the game: `AssetsManager.resolveModel/resolveAnimation` read the packed `.skmodel`;
  `AssetPaths.localPath` extracts it beside the source, where `LoaderAssetCodec` and `CookedModels.readFile` find it.
  A cooked file older than its source is ignored, so an editor never reads a stale one.

## Format v1

Big-endian. `"SKMD"`, version, then a deflated body: hasModel, parts (name, positions, uv0, uv1, normals, tangents,
colours, joints, weights, indices, material), bone count, skeleton tree (index, name, bind local, inverse bind),
embedded images; then clips (name, duration, channels with their sampler times/values/interpolation/components, root
offsets and their bone). Clips keep every key: no resampling (unlike `.skanim` export). A newer version or a foreign or
short file is refused with an `IOException`.

## For ANI review

- Clips are stored exactly as `AnimationLoader` returns them; `CookedModelEquivalenceTest` checks `jump.fbx` key by
  key. IK weights and warp windows only come from `.skanim`, which is not cooked.
- The game's pack path now applies a model's `.meta` root transform (it is baked at cook time). Before, the game
  loaded packed models with default import settings, because the `.meta` was looked up on disk.

## Not covered (other domains)

Runtime Assimp users left: `CpuMeshReader`/`ModelCpuMeshes.forPack` (AST, follow-up), `AssimpCollisionMeshReader`
(PHY), `JointRemap` (ANI).
