# Asset Browser

The Asset Browser is the shelf of things you can put in your scenes: 3D models, textures, sounds, animations and prefabs. It shows them by type, with previews, so you can find them without knowing which folder they live in.

## What it is

An **asset** is a file your game uses. The Asset Browser lists the assets of the open project in tabs by type and has a search box at the top. Unlike the [Project](project.md) window, it hides files that are not assets, such as settings files.

There is one tab per type: **Models**, **Animations**, **Textures**, **Materials**, **Sounds**, **Scripts**, **Shaders**, **Fonts**, **Data**, **Prefabs** and **Items**. A tab lists every file of its type wherever it is in the project's `Assets` folder, so a file you moved still shows. Images inside a model's own folder are hidden from **Textures** unless you tick **Show model textures**. Files you add with another program show when you come back to the editor. A model or texture that cannot be read has an X as its tile; the [Console](console.md) says why.

The engine's default assets are listed too, with a badge:

- **Engine**: not copied into the project; the game uses the engine's file.
- **Engine copy**: a copy in your project; the game uses your copy. **Modified** means you changed it, **Update available** means the engine's file changed since it was copied.

Right-click an **Engine** entry and choose **Copy into Project** to get your own copy to edit. Right-click a copy that is **Modified** or has an **Update available** and choose **Replace with Engine Version** to go back to the engine's file. Both can be undone with **Ctrl+Z**, edits included; a copy you changed since then is kept as it is. When copies you never edited have newer engine versions, a line at the top of the Asset Browser offers **Update** for all of them at once; edited copies are never updated without asking.

A **prefab** is a saved object, with all its components, that you can place again and again. To make one, right-click an object in the [Scene Hierarchy](hierarchy.md) and choose **Create Prefab**: it is listed in the **Prefabs** tab, under **In this project**. The copies you place stay linked to the prefab and follow its changes.

## How to use it

1. Pick a tab, or type part of a name in the search box.
2. Drag a model or a prefab into the [Game Viewport](game_viewport.md) to place it in the scene. A texture dropped where there is no object becomes a flat textured square.
3. Drag a texture, sound or animation onto an object, with any tool active, or onto a field in [Properties](properties.md) to use it there. An animation needs an object with a skeleton.
4. Right-click an asset for more actions:
   - **Spawn in Scene** places a prefab in the current scene.
   - **Apply to Selected** (on a texture or an animation) uses it on every selected object that has a model or a skeleton, and **Add to Selected** does it for a sound.
   - **Open in Animation Editor** plays a `.skanim` clip, and **Open in Animator** shows a controller. A double-click does the same.
   - **Properties** (on a texture or a sound of the project) shows its import settings in [Properties](properties.md).
   - **Show in Folder** opens its folder in your file explorer.
   - **Create Fracture Data** (on a model in the Models tab) saves the pieces of a model already cut into parts, such as one from Blender's Cell Fracture, as `<model>.skfracture` beside it. Parts named "anchor" stay fixed. The [Console](console.md) lists parts it left out or measured from their bounding box.
   - **Open in City Dialog** and **Regenerate City** (on a generated city in the Data tab, see below).
   - **Open in External Editor** opens it in another program, such as a paint program.
   - **Delete** removes the file itself, and asks first when a scene or another file uses it. The engine's own assets have no **Delete**. To rename or move a file, use the [Project](project.md) window.
5. Every placement and deletion can be undone with **Ctrl+Z**.

### Generated cities

A city made with [City from OpenStreetMap](city_import.md) is listed in the **Data** tab by its saved map data, `<city>.osm.json`, with a city icon. Its models, materials and prefab are in their own tabs.

- Double-click it, or right-click › **Open in City Dialog**, to open the dialog on its area, name and options, offline. **Generate** then rebuilds that city; change its name or area and it makes a new city instead.
- Right-click › **Regenerate City** rebuilds it for the project's physics backend with the options it was last built with. Scenes that use it show the rebuilt city when they are next opened.
- **Outdated** under its name means it was built for another physics backend, so its colliders do not fit: regenerate it.

Right-click empty space in the **Models** tab and choose **Import City from OpenStreetMap...** to make a new one.

To get new free assets, use the [Asset Store](asset_store.md). To turn a video into an animation, use [Video to Animation](video_to_animation.md).

## Related windows

- [Project](project.md): every file of the project.
- [Asset Store](asset_store.md): download free models, textures and more.
- [City from OpenStreetMap](city_import.md): build a city from map data.
- [Properties](properties.md): the fields that use assets.
