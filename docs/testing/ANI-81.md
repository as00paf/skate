# ANI-81: The replay keeps the asked time with many characters

A replay used to have room for 4 characters. The Feature Showcase, with about 3,000 animated bones, kept 0.6 s of a 4 s
buffer. The room now follows the characters in the scene and grows when more spawn.

## The memory limit

- The scene's **Replay** component has **Character Memory (MB)**, 128 by default. It never takes more than a quarter of
  the game's memory (the Java heap), whatever the field says.
- 128 MB keeps 60 s of about 26 characters of 65 bones at 30 frames a second. 12 of them need about 58 MB.
- Only what the scene needs is allocated. A Skate scene uses less than before.
- When it is full, the oldest moments are dropped, up to 256 KB at a time. The replay stays correct but is shorter:
  - the Replay screen shows the kept and the asked time: `0:07.6 / 0:13.1 (memory full, 60.0 s asked)`;
  - the log has one warning per recording, with the seconds kept when the memory first filled.
- The screen and the log also report a replay cut short by too many moving objects or particles. Their room is still
  fixed (256 moving objects and 8 spawning emitters a frame on average).

## Check it in the editor

1. Create a project from the **Skate** template. MainScene opens.
2. Click an empty place in the Scene Hierarchy so Properties shows the scene. Open **Replay**: *Character Memory (MB)*
   is 128.
3. Press **Play**, wait 20 seconds, press **Esc** and choose **Replay**. The time at the bottom left is about
   `0:00.0 / 0:20.0`, with no remark.
4. Press **Stop**. Set *Character Memory (MB)* to 1 and press **Play** again. Wait 20 seconds, press **Esc** and choose
   **Replay**. The time ends in about `0:13 (memory full, 60.0 s asked)`, and the replay plays normally from there.
5. Press **Stop** and open the **Console**: one warning says how much the replay keeps and names the field to raise.
6. Set the field back to 128.

No new demo object: any scene with a Replay component shows this, and MainScene has one.

## The CLI's video export

`skate op replay.export` no longer plays the scene twice when it has many characters. It asks for up to 4096 MB of
character memory, still within a quarter of its heap. If a recording is short all the same, the result says so in
`warnings`. A scene with more than about 256 objects moving in every frame can now get that warning where the export used
to play it again.

## Run by the agent

| Check | Shows |
|---|---|
| `PoseTrackTest`, `PoseRingTest` | 12 characters of 65 bones keep the asked 10 s, all present or 10 spawned while recording. No allocation per frame. At the limit the kept frames are whole. |
| `SceneReplaySystemTest`, `ReplayScreenSystemTest` | One warning per recording. The screen shows the asked time only when the replay is short. |
| `ShowcaseReplayGpuTest` | The real Feature Showcase, 4 s buffer: seconds 3 to 6 of a 6 s play export whole. |
| Editor window, Skate project, Character Memory 1 | `0:13.1 (memory full, 60.0 s asked)`; the replay plays. |

```bash
tools/herdr/build.sh run editor --project <skate project> --play --input docs/testing/ANI-81-replay.jsonl \
  --seconds 50 --shot 40 --shot 48
```

Not run by the agent: an Android device, an exported game, the Properties field by hand, French in a window.
