# SMP-77: Marble Run, Big Island, Parkour and Racing in French

## Steps

Create a new project from each template below (an older project keeps its old texts), press **Play**, open the pause menu
(**Esc**) and choose **Language**, so that it reads "Langue : Français". Close the menu.

1. **Marble Run**: read the box at the top left, then roll off the edge until no life is left.
   - Expected: "Niveau 1 : Les bases", "Vies", "Gemmes", "Temps"; then "PARTIE TERMINÉE" and "R pour rejouer".
2. **Big Island**: read the line under the crosshair, fly to a crate and aim at it, press **F6**, then **B**.
   - Expected: "Visez une caisse sur le plateau", "Caisse à … m :  B casser,  T lancer", "Partie sauvegardée (F9 pour la
     charger)", "Caisse cassée".
3. **Parkour**: run along the course and read the line at the top at each station.
   - Expected: every hint is in French, on one line, and names the keys. With a gamepad it names the gamepad's buttons, and
     the step hint says to push the stick only a little.
4. **Racing**: before you change the language, look at the start; then drive through the start line in French.
   - Expected: the **How to play** panel stands at the bottom right and covers no part of the car. In French: "Tour",
     "Temps", "Dernier tour", "Meilleur tour", and "Prochaine porte : la jaune".

## Automated

- `ProjectCreatorTest`: in a new project of every template, each text has a French version with the same values and keys.
- `MarbleRunPlayTest`: the level name comes from the string tables.

## Run by the agent (2026-12-29)

- Exported games in a window, with the input of `docs/testing/SMP-77-<template>.jsonl`: jobs `20261229-233611-samples-02c5`
  (Marble Run), `-234027-samples-939b` (Big Island), `-234550-samples-f962` (Parkour), `-232900-samples-3f3c` (Racing).
- Not seen in a window: Big Island's crate line and the messages for a broken, thrown or loaded crate, the win texts,
  Parkour's stations after the wall run, and the Parkour hints on a gamepad. The step hint was reworded after the run.
