# AST-61: `.skfracture` asset type (PHY-29 slice 29b)

## Nothing to test by hand yet

Nothing in the editor or the game reads a `.skfracture` yet:

- **Shattering**: PHY-29c (`SHATTER`, `DebrisSystem`) is the first runtime user. `FractureAssets.get` is the call it will make.
- **Editor**: the "Create fracture data" action (PHY-29 §6.2) and the fracture inspector (29f) don't exist yet.

`FractureAssetsTest` covers the behaviour headlessly:

- A `.skfracture` gets the `fracture` importer and loads by GUID through the project registry.
- Malformed files and files from a newer engine version load as null, with a reason.
- A changed file reloads once it is stable for two polls, and its version goes up.
- An export packs the `.skfracture` and the model it names, and the exported game loads it from the pack by GUID.

Hand-test steps arrive with PHY-29c: a crate with `DestructibleComponent.fracture` set breaks into its pieces.
