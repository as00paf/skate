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

**Before you start:** the window changes come from skate-editor (EDT). Run these steps on a build that has them: the
Type combo before Source, and Fontsource in the source list. You need internet access. Start the editor the way you
usually do (IntelliJ `PAFSK8`, or `.\gradlew.bat run` on Windows) and create a **new project**.

## 1. Filter by type

1. Open **Window › Asset Store**. Open the **Type** combo. It lists **Models**, **Textures** and **Fonts**.
2. Pick **Textures**. The Source combo lists only Poly Haven and ambientCG. Kenney, Quaternius, SimReady and
   Fontsource are not in it.
3. Pick **Fonts**. The source switches to **Fontsource**, which is the only one in the Source combo. The list shows
   font families in alphabetical order (no thumbnails), and the line under the toolbar reads "Fonts from Fontsource
   (fontsource.org)...".
4. Pick **Models** again. The source switches back to a model source, and model results show.

## 2. Browse and search fonts

1. With **Fonts** selected, search `bebas`. **Bebas Neue** is listed with the **Attribution** badge.
2. Search `handwriting`: this matches the category, not a name, so script fonts such as **Pacifico** and
   **Dancing Script** show up.
3. Pick **Roboto**. The details show the SIL Open Font License, the page `https://fontsource.org/fonts/roboto`, and
   the variants `400`, `400 italic`, `100`, ... `900 italic`, then `all (18)`. `400` is preselected.

## 3. Download and import a font

1. Pick **Bebas Neue**, variant `400`, click **Import**.
   - The status line says it was imported. In the Asset Browser, **Fonts** has `bebas-neue.ttf`.
   - The **Attribution** tab lists Bebas Neue, Fontsource, OFL-1.1.
2. Select `bebas-neue.ttf`: the font inspector shows its import settings (base size, spread, atlas width, charset).
3. Press **Ctrl+Z**: `bebas-neue.ttf` disappears and the Attribution tab no longer lists it. **Ctrl+Y** brings it back.
4. Pick **Roboto**, variant `all (18)`, **Import**. **Fonts** has a `roboto/` folder with 18 files, from
   `roboto-100-normal.ttf` to `roboto-900-italic.ttf`.

## 4. Use the font in game UI

1. In the scene, right-click › **UI › Canvas**, then add a **Text** under it. Give it a string key from
   `strings.properties` (for example `game.title`).
2. In the Text's inspector, set **Font** to `Fonts/bebas-neue.ttf` (pick it from the font list or drag it from
   the Asset Browser).
   - The text in the Scene view switches to Bebas Neue (tall, condensed capitals).
3. Press **Play**: the text renders in Bebas Neue in the game view.
4. Set the font to `Fonts/roboto/roboto-700-italic.ttf`: the text switches to bold italic Roboto.

## Checked by the agent

- `FontsourceProviderTest` (headless): search, paging, licence filtering, variants, download plans, and a full
  browse → download → import through `AssetStoreService` and `StoreImporter` with the real Bebas Neue TTF from
  Fontsource. The file lands in `Assets/Fonts/bebas-neue.ttf` with an OFL ledger entry, and the engine's font decoder
  (`AwtFontSource`) opens it.
- Live check of the Fontsource API (api.fontsource.org/v1) on 2026-12-21: 2,381 families; 2,334 OFL-1.1, 36
  Apache-2.0, 5 UFL-1.0, a few MIT/CC0/Unlicense.
- Not run by the agent: steps 1–4 in the window, because they need the EDT window change.
