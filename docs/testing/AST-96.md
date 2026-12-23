# AST-96: Manual test steps (Asset Store: filter by type, fonts)

The Asset Store now has a **Fonts** type, served by a new source, **Fontsource** (fontsource.org: Google Fonts and
other open fonts, about 2,400 families). The **Type** filter lists every type that some source offers. Picking a type
the current source does not have switches to the first source that has it.

| Variant you pick | Where it lands |
|---|---|
| One style (`400`, `700 italic`, ...) | `Assets/Fonts/<font>.ttf` (for example `Assets/Fonts/bebas-neue.ttf`) |
| `all (N)`, every weight and style | `Assets/Fonts/<font>/<font>-<weight>-<style>.ttf` |

Each file holds the font's default script subset (Latin for almost every font). Characters outside it (`Ā`, `ő`, ...)
are left out of the atlas, as for any font that lacks them. Re-importing the same font with another single style
replaces `<font>.ttf`, the way another resolution replaces a model. For several weights side by side, use `all (N)`.

Fonts under a licence the store does not know (for example `OFL-1.1 AND CC-BY-4.0`) are not listed, whatever the
licence filter says. SIL OFL, Ubuntu Font Licence, MIT and Apache fonts show the **Attribution** badge: the
Attribution tab lists them with their licence link.

**Before you start:** you need internet access. Start the editor the way you
usually do (IntelliJ `PAFSK8`, or `.\gradlew.bat run` on Windows) and create a **new project**.

## 1. Filter by type

1. Open **Menu › View › Windows › Asset Store**. Open the **Type** combo. It lists **Models**, **Textures** and **Fonts**.
2. Pick **Textures**. The Source combo lists only Poly Haven and ambientCG. Kenney, Quaternius, SimReady and
   Fontsource are not in it.
3. Pick **Fonts**. The source switches to **Fontsource**, which is the only one in the Source combo. The list shows
   font families in alphabetical order (an **A** icon instead of a thumbnail), and the line under the toolbar reads "Fonts from Fontsource
   (fontsource.org)...".
4. Pick **Models** again. The source switches back to a model source, and model results show.

## 2. Browse and search fonts

1. With **Fonts** selected, search `bebas`. **Bebas Neue** is listed with the **Attribution** badge.
2. Search `handwriting`: this matches the category, not a name, so script fonts such as **Alex Brush** and
   **Caveat** show up. The list is alphabetical, 40 at a time: **Load more** brings the next ones (Dancing Script,
   Pacifico).
3. Pick **Roboto**. The details show the SIL Open Font License, the page `https://fontsource.org/fonts/roboto`, and
   the variants `400`, `400 italic`, `100`, ... `900 italic`, then `all (18)`. `400` is preselected.

## 3. Download and import a font

1. Pick **Bebas Neue**, variant `400`, click **Import**.
   - The status line says it was imported. In the Asset Browser, **Fonts** has `bebas-neue.ttf`.
   - The **Attribution** tab lists Bebas Neue, Fontsource, OFL-1.1.
2. In the **Project** window, open **Assets › Fonts** and select `bebas-neue.ttf`: Properties shows a sample of the font and its import settings (base size, spread, atlas width, charset).
3. Press **Ctrl+Z**: `bebas-neue.ttf` disappears from the Asset Browser and the Project window, and the Attribution tab no longer lists it. **Ctrl+Y** brings it back.
4. Pick **Roboto**, variant `all (18)`, **Import**. **Fonts** has a `roboto/` folder with 18 files, from
   `roboto-100-normal.ttf` to `roboto-900-italic.ttf`; the Project window shows it without a refresh.

## 4. Use the font in game UI

1. Right-click the viewport › **UI › Canvas**, then, with the Canvas selected, right-click › **UI › Text**. In
   Properties › UI Text, set **Key** to one from `Assets/strings.properties` (a new project has `project.name`).
2. In the Text's inspector, set **Font** to `Assets/Fonts/bebas-neue.ttf` (pick it from the font list or drag it from
   the Asset Browser).
   - The text in the Scene view switches to Bebas Neue (tall, condensed capitals).
3. Press **Play**: the text renders in Bebas Neue in the game view.
4. Set the font to `Assets/Fonts/roboto/roboto-700-italic.ttf`: the text switches to bold italic Roboto.

## Checked by the agent

- `FontsourceProviderTest` (headless): search, paging, licence filtering, variants, download plans, and a full
  browse → download → import through `AssetStoreService` and `StoreImporter` with the real Bebas Neue TTF from
  Fontsource. The file lands in `Assets/Fonts/bebas-neue.ttf` with an OFL ledger entry, and the engine's font decoder
  (`AwtFontSource`) opens it.
- Live check of the Fontsource API (api.fontsource.org/v1) on 2026-12-21: 2,381 families; 2,334 OFL-1.1, 36
  Apache-2.0, 5 UFL-1.0, a few MIT/CC0/Unlicense.
- In the editor window (EDT-271), on a new project: `docs/testing/EDT-271-store.jsonl` plays steps 1 to 3, then
  `docs/testing/EDT-271-use.jsonl` plays step 4 (`build.sh run editor --project <project> --script <file>`).
