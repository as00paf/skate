# ECS-10 test steps (Tag on GameObject)

The object layer that came with this task was unused and is gone (ECS-90). Physics collision layers and terrain layers are separate features and still work.

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.GameObjectTagTest"` -> 3 tests PASSED.
2. Editor, File > New Project: the scene opens; set a tag on an object, save and reopen the scene: the tag is still there.
