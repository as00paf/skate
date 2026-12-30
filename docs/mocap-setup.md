# Video to Animation: technical notes

How to install and use it is in the editor's Help, article **Video to Animation**
(`src/main/resources/editor/help/<language>/video_to_animation.md`). This file is for people who work on the engine.

The window checks the setup each time it opens, off the UI thread and without a download: `versions` when the pose model
is not on the computer yet, else `check`. **Check setup** and **Create animation** run `versions` before they download
the model (`pose_landmarker_heavy.task`, about 30 MB), which is kept in the user data folder: `%APPDATA%\Skate\mocap` on
Windows, `~/Library/Application Support/Skate/mocap` on macOS, `~/.config/skate/mocap` on Linux. A model file set in
Setup is never downloaded over.

## Which MediaPipe API is used

The script uses MediaPipe's **Tasks API** (`PoseLandmarker` in video mode) with the model above. MediaPipe 0.10.14
and newer removed the old `mp.solutions` API, so the Tasks API is the only one current releases have. When the Tasks
API cannot run (no model because the download failed, or an old MediaPipe without it) and the installed MediaPipe
still has `mp.solutions.pose`, the script falls back to it; Check setup then says "legacy solutions API" and why.
When neither works, Check setup and Create animation fail with "No MediaPipe pose API works" and the reason for each.

On Linux the Tasks API needs the system's OpenGL ES library (`sudo apt install libgles2` on Ubuntu); without it
the error names `libGLESv2.so.2`. Windows and macOS need nothing extra.

## Limits

- One person per video (MediaPipe's default).
- Twist around a limb's own axis (forearm roll) and fingers are not captured.
- Without root motion the clip stays in place (the hips over the origin). Root motion follows the foot on the
  ground, so it drifts on long clips and does not capture jumps' height above the ground.
- The script was checked against MediaPipe 1.2.2 and OpenCV 5.0 from pip (Python 3.12, Linux): Check setup reports
  the Tasks API and a test video gave a `.skanim` on the skater rig. Whether the motion faces the right way
  (MediaPipe x right, y down, z away from the camera -> engine Y-up, facing +Z) still needs a look in the editor.

## Landmark file format (version 1)

`mediapipe_extract.py extract` writes JSON (with `--start-frame S --end-frame E`, only those frames, `t` starting at 0
on frame S, and `"start_frame": S`):

```json
{ "version": 1, "source": "mediapipe 1.2.2", "api": "tasks", "fps": 30.0, "width": 1280, "height": 720,
  "frames": [ { "t": 0.0, "world": [[x, y, z, visibility] x 33], "image": [[u, v] x 33] },
              { "t": 0.033, "world": null } ] }
```

`world` is MediaPipe's world landmarks (metres, origin between the hips), `image` the normalized image positions,
and `null` means no person was detected in that frame. While running, the script prints `{"progress": 0..1}` lines
and, on failure, `{"error": "..."}` with exit code 1. `api` is the pose API that ran (`tasks` or `solutions`).
