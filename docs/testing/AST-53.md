# AST-53: bundled OSM tile for the city demo

No scene content yet: this task bundles the data and the offline entry point. Nothing in the editor calls it until
the Feature Showcase gets its city area (TLG) or the city dialog (EDT-71) gets a "bundled sample" choice.

What ships:

- `assets/Data/Osm/barcelona_macba.osm.json` (`engine:Data/Osm/barcelona_macba.osm.json`, 283 KB): the Overpass
  response for the MACBA square in Barcelona (about 270 m x 280 m, 160+ buildings, 80 roads and paths), as of
  2026-12-07. Not in the engine catalog: never copied into projects or packed into a game.
- `assets/Data/Osm/LICENSE.txt`: its ODbL notice, source, area and date.
- `CityGenerator.generateSample(OsmSamples.BARCELONA_MACBA, backend)`: builds the city into the project from that
  file, with no network. Like a fetched city, the snapshot is copied to `Assets/Data`, the import is recorded in the
  attribution ledger, and an export writes "Map data © OpenStreetMap contributors, ODbL 1.0" into `CREDITS.txt`.

Checked headlessly by `OsmSampleTest` (generation offline, colliders, ledger, export credits, licence notice).
Once the showcase area exists, the human test is: create a Feature Showcase project with the network off, find the
city area (buildings and roads around the MACBA), and export: `CREDITS.txt` names OpenStreetMap under ODbL.
