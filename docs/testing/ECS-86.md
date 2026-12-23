# ECS-86: a project's game.skills is loaded when it opens

What changed: opening a project (or starting an exported game) reads its skills from `Assets/Data/game.skills`. A file
that cannot be used gives a warning in the **Console** and the game has no skills. Nothing uses the skills in the editor
or a scene yet: that comes with the next slices of the skills system (GPL-97).

## A bad file warns

1. Create a project (**File > New Project**), then close it.
2. In the project's folder, create `Assets/Data/game.skills` with the text `{ not json`.
3. Open the project and look at the **Console** window (**View > Windows > Console**).
   - Expected: a warning that starts with `Could not read game.skills`. The project opens normally.
4. Close the project and replace the text with a skill in a tree that does not exist:

   ```json
   { "skills": [ { "id": "dash", "tree": "body", "nameKey": "dash.name", "descriptionKey": "dash.desc" } ] }
   ```

5. Open the project.
   - Expected: a warning that starts with `Skills ignored:` and names the unknown tree.

## A good file is silent

6. Close the project and replace the text with:

   ```json
   {
     "trees": [ { "id": "body", "nameKey": "body.name" } ],
     "skills": [ { "id": "dash", "tree": "body", "nameKey": "dash.name", "descriptionKey": "dash.desc" } ]
   }
   ```

7. Open the project.
   - Expected: no warning about skills.
8. Close it, add `"requiresQuests": ["rescue"]` to the skill and open it again.
   - Expected: one warning, `Skill 'dash' requires unknown quest 'rescue'`, unless the project has that quest.

## Run by the agent

- Steps 2 and 3 in the editor window on a Feature Showcase (`docs/testing/ECS-86.jsonl`): the Console shows
  `Could not read game.skills` and the project opens.
- `ProjectRuntimeTest` covers every case above, a skill unlocked by a completed quest, and the save round trip.

Not run by the agent: steps 4 to 8 in the window.
