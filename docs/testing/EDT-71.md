# EDT-71: map widget and city dialog (AST-17 slice b)

Build a 3D city from OpenStreetMap for an area you pick on a map. You can run part A without a network. Parts B and C need one.

## Setup

1. Start the editor and create a new project from the **Empty** template, or open any project. Keep its default scene open.
2. Open the hamburger menu, then **File › Import City from OpenStreetMap...**. The **City from OpenStreetMap** dialog opens. The entry is greyed out when no project is open.

## A. Offline: the bundled sample

1. Click **Use Sample**. The map centres on the MACBA square in Barcelona.
   - A blue area box with corner and edge handles is drawn over it. Its size is shown on the box (for example `400 m × 400 m (0.16 km²)`).
   - Building outlines (grey), roads (dark), parks and water (green) and the chunk grid (orange lines) are drawn on the map.
   - The **Area** line, the stats line (`N chunks, N triangles, N collision boxes`) and the **Attribution** line (© OpenStreetMap contributors) are filled in.
   - With no network, the map tiles stay grey and an offline note shows in the top-left corner of the map. The overlay still draws.
2. Type `Sample City` in **Name**. Leave the defaults, then click **Generate**.
   - The message reads that the city was generated.
   - A `City Sample City` object appears in the Hierarchy and is selected. The viewport shows buildings and roads around the origin.
   - The Asset Browser shows `sample_city.prefab` (Prefabs tab), the chunk models in `Assets/Models/sample_city/` (Models tab) and `sample_city.osm.json` (Data tab). Files are named from the city name in lower case.
3. Press **Edit › Undo** (Ctrl+Z). The city object leaves the scene. **Redo** (Ctrl+Y) brings it back. The generated files stay in place.
4. Open **Project Settings** and switch the physics backend to **Simple**, then reopen the dialog.
   - The yellow Simple-backend note shows: colliders are boxes.
   - The list under "1 cities were built for another physics backend" names `Sample City`. Click **Regenerate**: the message reads that it was rebuilt, and the list empties. Switch the backend back afterwards.

## B. Online: pick an area on the map

1. Scroll the wheel over the map to zoom in and out on the cursor. Drag to pan. The arrow keys pan while the map is hovered.
   - Tiles load in from the centre outwards.
   - The © attribution sits in the bottom-right corner. Clicking it opens the copyright page.
2. Paste `https://www.openstreetmap.org/#map=17/48.8566/2.3522` into **Where** and click **Go**. The map jumps to Paris and picks a 500 m square.
3. Type `Place de la Bastille` in the search field and press Enter. Up to 5 matches are listed. Click one: the map shows it, its area is picked, and **Name** is filled in.
4. Tick **Select area** and drag on the map. A new box is drawn.
   - Drag its corners or edges to resize it, and drag inside it to move it.
   - It cannot grow past 4 km²: the opposite corner stays still and the box stops growing.
   - Untick **Select area** to pan by dragging again.
5. The size buttons (250 m to 2 km) put a square of that size around the map centre.
6. Click **Fetch**. A message shows while the data downloads.
   - **Cancel** stops the download.
   - When the download finishes, the overlay and stats appear.
   - Move the area afterwards: the message asks you to fetch again, and **Generate** is disabled until you do.
7. Fetch again, then click **Generate**. The city is added to the scene as in A.2.

## C. Editor Settings › Map

1. Open **Edit › Editor Settings** and choose the **Map** page.
2. Set **Tile URL** to `ftp://x/{z}/{x}/{y}.png` and press Save. A red message says the URL must start with https:// and the URL is not saved. Clear the field again.
3. **Clear Map Cache** deletes the downloaded tiles. Reopen the dialog: the tiles download again.
4. **Overpass URL** has a reset button that restores `https://overpass-api.de/api/interpreter`.

## Not in this slice

The Asset Browser context-menu entries from AST-17 §8 (Models tab "City from OSM", "Generate city…" on a snapshot) are not part of this task. Use the File menu instead.
