# PHY-39: Vehicle and Joint inspectors (manual test)

Any project made from the **Feature Showcase** template works. Open `FeatureShowcase` and use the legend to fly to the **Vehicle** area, then the **Joints** area. Each edit below can be undone with Ctrl+Z.

## Vehicle

1. In the Hierarchy, select **`[Vehicle] Car`**. In the Inspector, the **Vehicle** component shows eight fields: **Suspension Rest Length**, **Spring Stiffness**, **Spring Damping**, **Max Suspension Force**, **Max Engine Force**, **Max Brake Force**, **Max Steer Angle** and **Tyre Friction**. Hover each label: a tooltip explains it and gives its unit.
2. Drag **Max Steer Angle** far to the right: it stops at **1.5**. Drag **Suspension Rest Length** to the left: it stops at **0.01**. No field goes below 0. Press Ctrl+Z until both are back to their first values (Suspension Rest Length is 0.25 on this toy car).
3. Under the fields, the section **Wheels (4)** lists **Wheel 1 (steers)**, **Wheel 2 (steers)**, **Wheel 3 (driven)** and **Wheel 4 (driven)**. Each one shows **Mount Offset**, **Radius**, **Steers** and **Driven**, all with tooltips, and a **Remove** button under them. Make the Inspector as narrow as it goes: nothing sticks out past its right edge.
4. Drag **Radius** of Wheel 1 and release: it stays between **0.05** and **3**. One Ctrl+Z puts the whole drag back.
5. Tick **Driven** on Wheel 1: its title becomes **Wheel 1 (steers, driven)**. Ctrl+Z unticks it.
6. Click **Add Wheel**: **Wheels (5)** appears, and Wheel 5 sits 1 m behind Wheel 4 (Mount Offset Z is −1.55, radius 0.2) and is **driven**. Click **Remove** on Wheel 5: back to four. Ctrl+Z twice brings Wheel 5 back, then removes it again.
7. Set **Suspension Rest Length** to **0.6** and press **Play**: the car drops and rides visibly higher than before. Stop, and press Ctrl+Z to restore 0.25.
8. Click **Remove** on Wheel 1 and Wheel 2 (the front wheels) and press **Play**: the nose drops onto the floor. Stop, and press Ctrl+Z twice.

## Joint

1. Select **`[Joints] SliderBlock`**. In the **Joint** component, **Connected Body** reads **World (static anchor)**. Hover it: the tooltip says you can pick a body or drag one from the hierarchy.
2. Drag **`[Joints] HingePendulum`** from the Hierarchy onto the **Connected Body** combo and drop it: the combo now reads `[Joints] HingePendulum`, and a **Connected Anchor** row appears.
3. Drag **Camera** (no rigid body) onto the combo: nothing changes. Dragging `[Joints] SliderBlock` onto its own combo does nothing either.
4. Press Ctrl+Z: Connected Body reads **World (static anchor)** again.
5. Open the combo: it lists World and every rigid body in the scene except the slider block itself.

## Translated

Switch the editor to French (**Settings › Editor Settings… › Language › Français**). The car shows **Longueur de suspension au repos**, **Raideur des ressorts**, …, **Roues (4)**, **Roue 1 (directrice)**, **Point de fixation**, **Rayon**, **Directrice**, **Motrice**, **Ajouter une roue** and **Retirer**. The joint shows **Corps connecté**. Every tooltip is in French. Switch back to English.
