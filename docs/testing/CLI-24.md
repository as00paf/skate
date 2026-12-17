# CLI-24: dry-run and failed batches save nothing (BUG-034)

Automated: `OperationCommandsTest` (`DryRun_OpAndBatchSaveNothing`, `Batch_ThatFailsPartwaySavesNothing`,
`Batch_ThatSucceedsSaves`) compares every project file byte for byte.

Manual check with an installed `skate`:

1. `skate create probe`, then `cd probe`.
2. `echo '{"op":"entity.create","args":{"scene":"MainScene","name":"DryProbe"}}' > dry.jsonl`
3. `skate batch . dry.jsonl --dry-run`: prints the created entity and no `"saved"` line.
   `grep -c DryProbe Scenes/MainScene.scene` prints `0`.
4. `skate op entity.create . --scene MainScene --name DryProbe2 --dry-run`, then `grep -c DryProbe2 Scenes/MainScene.scene`: `0`.
5. Failing batch: `printf '%s\n%s\n' '{"op":"entity.create","args":{"scene":"MainScene","name":"FailProbe"}}' '{"op":"scene.entities","args":{"scene":"Nope"}}' > fail.jsonl`,
   `skate batch . fail.jsonl` exits 1; `grep -c FailProbe Scenes/MainScene.scene` prints `0`.
6. Committed batch: `skate batch . dry.jsonl` prints a `"saved"` line; `grep -c DryProbe Scenes/MainScene.scene` prints `1`.
7. Editor (unchanged behaviour): edit a scene, close the project from the menu: the edit is saved as before.
