# NET-42: hosting no longer slows the game

1. Create the Feature Showcase (or open one) and press **Play**. Wait until "Loading..." is gone.
2. In **Demo areas**, click **Systems**, then **Online (Host / Join, race)**. Note how smoothly the scene runs.
3. Click **Host**. Expected: the panel says "Hosting, 1 / 2 players. Players join with" and this computer's address
   (for example 192.168.1.20:27015), and the game stays as smooth as before.
4. Click **Leave**. Expected: the panel is offline again and the smoothness does not change.

Measured in a window (frames per second, 2 s averages, before the fix then after it):

| | Offline | Hosting before | Hosting after |
|---|---|---|---|
| Editor Play | 46 to 65 | 3 to 6 | 53 to 68 |
| Exported game | 57 to 80 | 5 to 8 | 71 to 80 |
