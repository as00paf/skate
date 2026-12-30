# Video to Animation

Video to Animation turns a video of a person into an animation for your character. Film yourself doing a move, and the character can repeat it. This is called **motion capture**, or **mocap**.

## What it is

The window watches the video frame by frame, finds the person's pose (head, arms, legs) and builds an **animation clip** for the character's skeleton. Everything happens on your computer: nothing is uploaded.

You can also import a mocap file made by another program (BVH, FBX or glTF).

The pose detection uses Python with the MediaPipe library. You install them once on your computer. When the window opens, it checks them and shows the result at the top.

## Set it up once

If the top of the window says **Ready**, skip this part.

1. Install **Python 3.10 or newer** from https://www.python.org/downloads/. On Windows, tick **Add python.exe to PATH** in the installer.
2. Open a terminal (or the [Shell](shell.md) window) and install the two packages:

```
python -m pip install mediapipe opencv-python
```

3. Back in this window, click **Check setup**. It also downloads the pose model (about 30 MB) the first time. The model is kept for all your projects.

If it does not work:

- **Python was not found**, but you installed it: close the editor and open it again, or open **Setup** and type the full path of `python.exe` in **Python**. The `python` that Windows offers through the Microsoft Store is only a shortcut, not a real Python.
- **You use a virtual environment**: type the path of its `python.exe` in **Python**, for example `C:\skate-mocap\Scripts\python.exe`, and install the packages with that Python.
- **No internet on this computer**: download `pose_landmarker_heavy.task` from the MediaPipe Pose Landmarker page on another one, copy it here and choose it in **Model file**. Otherwise, leave **Model file** empty.
- **MediaPipe could not open the pose model**: update the packages with `python -m pip install --upgrade mediapipe opencv-python`. On Linux, also install `libgles2`.

## How to use it

1. Check that the top of the window says **Ready**. If not, follow the steps above.
2. Click **Choose video...** and pick a video (mp4, mov, avi, mkv or webm). A clear, full-body shot with one person works best.
3. Move the **Frame** slider to check that the detected pose follows the person.
4. Set the options:
   - **Character**: the skater, or the selected object if it has a skeleton.
   - **Smoothing**: removes jitter. Too much can soften fast moves.
   - **Root motion**: moves the character through the scene as the person moves. Off keeps the move in place.
   - **Lock feet**: keeps the feet planted while they touch the ground.
5. Click **Create animation** and wait. **Cancel** stops it.
6. The clip is saved in `Assets/Animations`. Click **Show in Project** to find it, then drag it onto an object with an **Animator**.

If only a small part of the motion matched the character's bones, the window warns you. Try a clearer video or another character.

## Related windows

- [Asset Browser](asset_browser.md): the animations of the project.
- [Project](project.md): the new clip in `Assets/Animations`.
- [Properties](properties.md): the Animator that plays the clip.
