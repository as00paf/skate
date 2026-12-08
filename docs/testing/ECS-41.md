# ECS-41 — Shattered props break into debris in Play: how to test

The debris system (PHY-51) is now started by the engine and handed to the destruction system. A SHATTER prop with
fracture data breaks into its pieces in Play and in the exported game; before, it simply disappeared. The number of
live pieces follows the project's graphics quality: Low 96, Medium 192, High and Ultra 256.

You need a pre-fractured model: one mesh part per piece, for example a Blender Cell Fracture export.

1. Open a scene with a floor (MainScene works). Import the fractured model, right-click it in the Asset Browser and
   choose **Create Fracture Data**: a `.skfracture` appears beside it.
2. Add an object with that model, a **Rigid Body 3D** (mass 20), a **Box Collider 3D** and a **Destructible** with
   Mode **Shatter**, **Fracture** set to the `.skfracture`, **Integrity** 1 and **Impact Threshold** 0. Raise it 3 m
   above the floor.
3. Press Play. **Expected:** it falls, and on landing it disappears and its pieces appear where its parts were, fly
   apart a little and fall to the floor. After about 10 s each piece shrinks away.
4. Stop. The object is back as saved, and no pieces are left in the hierarchy.
5. Budget (optional): in Project Settings set Graphics Quality to **Low**, place many copies of the object (or one
   with more than 96 pieces in total) and press Play. **Expected:** at most 96 pieces are on screen at once; the
   oldest settled ones vanish first as new ones appear.

Automated: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.core.DestructionWiringTest" --tests "com.pafoid.skate.engine.core.DebrisSettingsTest"`.
