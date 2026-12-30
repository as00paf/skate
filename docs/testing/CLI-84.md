# CLI-84: a save never removes what another program changed in a scene or the project file

You need an MCP client with `skate-mcp`, a terminal, and a project **Disk** whose scene is `MainScene`.

1. In the MCP client call `project_open` with the project, then `entity_create` (`scene` MainScene, `name` Mine).
2. In the terminal: `skate op entity.create . --scene MainScene --name FromCli`.
3. Call `save`. It fails, names `Scenes/MainScene.scene` and both ways on: `scene.reload` or `scene.save` with `overwrite`
   true. The file still holds **FromCli** and not **Mine**.
4. Call `scene_reload` (`scene` MainScene). `scene_entities` lists **FromCli** and no longer **Mine**. Create **Mine** again and call
   `save`: the file holds both.
5. Do steps 1 to 3 again with other names, then call `scene_save` with `overwrite` true: the file holds the entity of the MCP
   session and not the one of the terminal. `save` works again.
6. The project file: call `project_setTargetFps` with 60, run `skate op project.setTargetFps . --fps 30` in the terminal,
   and call `save`. It is refused and names `project.reload` and `project.save`. Both work as in steps 4 and 5.
7. An edit that writes the project file at once: run `skate op project.setTargetFps . --fps 90` in the terminal, then call
   `audio_editBuses` with `{"audio": {"musicVolume": 0.5}}`. It is refused with the same message, and the volume is unchanged.
8. `project_close` without saving still works with `discard` true.

`skate op` reads the project, changes it and saves it in one run. When another program changes the file to save in between, it
saves nothing and says `run it again`. A batch did so already.

A prefab that is open as its own scene is checked too (EDT-361). Not checked: a scene file that another program deleted (a save writes it again).

Checked by the agent on headless sessions, the ones the MCP server opens: steps 1 to 7 by `DiskRefusalTest`, the `skate op`
case by `OperationCommandsTest`. The steps were not played through an MCP client.
