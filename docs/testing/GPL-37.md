# GPL-37: prefab and showcase generation without asset loads

New projects now generate their scenes from path references only. Models, textures, clips and the skater controller
load when the scene opens, not while it is generated. Nothing should look or play differently.

Needs the ECS change that builds an animated character's skeleton when its scene opens (requested with this task).
Without it, the skater and the showcase characters stand still in bind pose.

## Steps

1. Start the editor, choose **New Project**, keep the **Skate Game** template, and create the project.
   - Expected: `MainScene` opens with the skatepark, the board, the skater (with hat and glasses) and the HUD, the same
     as before. The floor has its asphalt texture and the obstacles have their concrete, wood and metal textures.
2. Press **Play** and skate for a few seconds: push, ollie, then step off and walk.
   - Expected: the skater animates (idle, riding, walking). The Console shows no "no skeleton on this object" error.
3. Stop, then create a second project from the **Feature Showcase** template.
   - Expected: the `FeatureShowcase` scene opens with every area. In the Animation area the characters walk in Play, and
     in the Physics area the ragdoll character goes limp when its ragdoll is triggered.
4. Close the project and reopen it from **Recent Projects**.
   - Expected: both scenes look and play the same as in steps 1–3.
