# CLI-66: headless runs start with no skill progress

There is no scene content: this changes only how the CLI and MCP play a scene, and the Feature Showcase gets its skill
tree in slice 97l. Nothing here needs testing by hand. `RunProgressTest` covers the reset and `SkillsCliTest` defines,
unlocks and lists a tree through `skate batch` and `skate op`.

`scene.run`, `scenario.run`, captures and replay exports start with every profile at level 1, with its starting points
and no ranks. The progress of your own exported games is not touched.
