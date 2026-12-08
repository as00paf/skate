# REN-54: wind settings, how to test

Every wind parameter of the scene's **Environment** is in its **Wind** section, with English and French labels and
tooltips:
- Wind Preset;
- Wind Direction, Wind Speed;
- Gust Strength, Gust Scale;
- Turbulence;
- Animate In Editor;
- Wind Cycle Button.

The numbers now stay in range:

| Setting | Range |
|---|---|
| Direction | 0 to 360° |
| Speed | 0 to 50 m/s |
| Gust Strength | 0 to 1 (above 1 a gust would turn the wind back) |
| Gust Scale | 0 to 500 m (0: no gusts) |
| Turbulence | 0 to 1 |

Values from a scene file or a script are clamped the same way.

1. Open a scene, select the root to show the Environment, and open its Wind section.
   - Expected: the eight rows above, each with a tooltip on hover.
2. Drag Wind Speed and Gust Strength below 0 and far up.
   - Expected: they stop at 0 and at 50 (speed) or 1 (gust strength).
   - The other numbers stop at the bounds in the table.
3. Switch the editor language to French.
   - Expected: every row of the Wind section is in French (Direction du vent, Vitesse du vent, Force des rafales,
     Échelle des rafales, Turbulence, Animer dans l'éditeur, Bouton de cycle du vent, Préréglage de vent).

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.environment.WindSettingsTest"`:
- the set of wind fields;
- EN and FR label and tooltip keys;
- each `@Range`;
- engine-side clamping, NaN included;
- gusts never reverse the wind.
