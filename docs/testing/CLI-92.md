# CLI-92: agents search the asset stores and download from them

Three new operations use the stores of the editor's Asset Store window: `asset.searchStores`, `asset.getStoreAsset` and
`asset.downloadStoreAsset`. No scene content: the operations work on any project.

## Steps (Git Bash, with the `skate` CLI installed and a network connection)

1. `skate create Stores --template empty --dir /tmp/skate-92`, then `cd /tmp/skate-92/Stores`.
2. `skate op asset.searchStores . --text table --limit 3`
   Expected: `results` with a `license`, `authors` and `page` each; `stores` lists `polyhaven`, `kenney`, `quaternius` and
   `simready`, with `"download":"by hand"` for Kenney and Quaternius.
3. `skate op asset.getStoreAsset . --store polyhaven --id WoodenTable_01`
   Expected: license `CC0-1.0`, the author, and `variants` from `gltf-1k` up.
4. `skate op asset.downloadStoreAsset . --store polyhaven --id WoodenTable_01`
   Expected: the `folder` it was imported to, under `Assets/`. `.skate/attribution.json` names Poly Haven, the author, the
   license and the page. Open the project in the editor: the model is in the Asset Browser, and the **Attribution** tab of
   **Asset Store** lists it.
5. `skate op asset.downloadStoreAsset . --store kenney --id mini-skate`
   Expected: exit 1, and a message with the page to download the zip from. Download it, then run the command again with
   `--file <path of the zip>`. Expected: the pack is imported.
6. In the editor, **Asset Store** still searches, downloads and imports as before (its download code moved).

## Automated

`StoreOpsTest` (a fake store, no network): search, license, a store that needs a key, download with its credit and undo, a
pack downloaded by hand.
