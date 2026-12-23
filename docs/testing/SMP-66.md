# SMP-66: player name and failure cause in the Showcase online race

- The **Online race** panel has a **Your name** field. The name is sent when you host or join.
- A new **Players** list shows who runs in each lane.
- A failed join, or a game that the host ended, shows a translated reason and its code (`ctx.net.failureCause`).

## Setup

1. Create a new project from the **Feature Showcase** template (an older project keeps its old panel).
2. Export it for desktop, so that you can run two games on one computer.

## 1. Failed join (one game)

1. Press Play in the editor. In the area list open **Systems** and click **Online (Host / Join, race)**. The panel shows
   the fields **Your name** and **Address or code**, and under **Players** your name in lane 1 and `Lane 2: pacer`.
2. Leave the address empty and click **Join**. After about 5 seconds the status reads
   `Failed: the host did not answer (hostUnreachable)`.
3. **Esc**, switch the language to French and resume: `Échec : l'hôte ne répond pas (hostUnreachable)`. Switch back.

## 2. Names (two games)

1. In the editor's game, click **Your name**, type `Grace` and click **Host**. Allow private networks if Windows asks.
   Under **Players**: `Lane 1: Grace`.
2. Start the exported game, open **Online** in it, type `Ada` as the name, leave the address empty and click **Join**.
   Both games show `Lane 1: Grace` and `Lane 2: Ada`.
3. In the editor's game click **Leave**. The exported game shows `Game ended: the host left (hostLeft)`, and its lane 2
   is the pacer again.
4. In the exported game click **Leave**: the status is back to `Offline, 1 player. ...`.

While you type, the letters may also press the showcase's keys: **O** starts the race, W A S D move the camera. A race
that starts offline goes back to the lobby when you host.

## Automated (run by the agent)

- `FeatureShowcaseOnlineTest`: typed names reach the other game (also one that starts with `@`), a join without a host
  shows `hostUnreachable`, a host that leaves shows `hostLeft`, **Leave** clears it, and the panel fits a phone, 4:3,
  16:9 and 32:9.
- `Scenarios/areas/online` and `Scenarios/areas/online-clients`.
- One capture of the panel in English with a 24-character name.

## Not run by the agent

Two real games over the network, typing with a keyboard, the French panel in a window, and the causes that need the
online service or Steam.
