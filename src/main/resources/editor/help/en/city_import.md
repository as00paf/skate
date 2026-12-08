# City from OpenStreetMap

City from OpenStreetMap builds a 3D city from real map data: buildings, roads and paths, parks and water, and a ground plane. It is a quick way to get a real street layout to skate in.

## What it is

You pick an area on a map. The editor downloads that area's OpenStreetMap data once (a snapshot), then builds the city from it: models cut into chunks, materials you can restyle, colliders, and a prefab. The prefab is added to the open scene.

The data is © OpenStreetMap contributors under the ODbL licence. The editor records this in the project's credits, which an exported game includes.

## How to use it

1. Open a project and choose **File > Import City from OpenStreetMap...**.
2. Pick the area, in any of these ways:
   - Paste an openstreetmap.org link or coordinates like `48.8566, 2.3522` in **Where** and press **Go**.
   - Type a place in the search box and press **Search**, then click a result.
   - Tick **Select area** and drag on the map. Drag the area's corners or edges to resize it, and its inside to move it.
   - Click a **Size** to put a square of that size around the centre of the map.
   - Click **Use Sample** for a bundled area of Barcelona that needs no network.
3. Click **Fetch**. The map then shows the buildings, roads and parks found, and the chunk grid.
4. Choose what to **Include**, how much to **Simplify**, and which parts get **Colliders**. The line below shows the chunks and triangles.
5. Click **Generate**. The city is written into the project and added to the scene. **Edit > Undo** takes it out of the scene; its files stay in the project.

Moving the map: drag it, use the mouse wheel to zoom, double-click to zoom in, or use the arrow keys.

An area is at most 4 km². When the project uses the Simple physics backend, colliders are boxes and collisions are approximate. If you change the physics backend later, the dialog lists the cities to **Regenerate**: this works offline from their saved data.

A generated city stays in the [Asset Browser](asset_browser.md)'s **Data** tab. **Open in City Dialog** there brings back its area, name and options: **Generate** then rebuilds it, without adding it to the scene again. The Asset Browser also shows **Outdated** on a city built for another physics backend, with **Regenerate City** in its menu.

The map tiles come from OpenFreeMap. You can use your own tile provider, change the Overpass server or clear the map cache in [Editor Settings](editor_settings.md) under **Map**.

## Related windows

- [Asset Browser](asset_browser.md): the generated models, materials and prefab, and each city's saved data to open or regenerate.
- [Editor Settings](editor_settings.md): map tiles, Overpass server, map cache.
