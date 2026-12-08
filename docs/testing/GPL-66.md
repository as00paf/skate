# GPL-66: surface particles on landings, sharp turns and bails

The skater now raises the surface's particles (REN-64 presets) where it touches the ground:
- **Landing** from the air: a burst under the board, bigger for a harder landing. Very soft landings (under 2 m/s)
  raise nothing.
- **Sharp turn** on the board: a smaller burst under the board, repeated every 0.25 s while the turn lasts. Riding
  straight or carving gently raises nothing.
- **Bail**: a burst under the body.

Each surface has its own look: concrete dust, sand puffs, snow spray, dirt kicks, sparks on metal. Ice raises
nothing. On a terrain, the dust takes the ground's colour from its macro map (pale beach sand, red desert sand).

All amounts and thresholds are on the skater's **Skate State › Surface Response** (Particles, Landing Particle Impact,
Particles per Impact, Max Particle Amount, Turn Particle Acceleration, Turn Particle Interval, Turn Particle Amount,
Bail Particle Amount), with tooltips in English and French.

## Steps

1. Create a project from the Skate game template (or open one) and open **MainScene**. Press **Play**.
2. Get on the board, push to speed, and ollie (jump) so you land hard.
   - Expected: a small puff of grey concrete dust where the board lands.
3. At speed, turn sharply left or right.
   - Expected: small dust bursts under the board during the turn, a few per second. Riding straight: none.
4. Bail (for example, land a trick badly or ride into a wall).
   - Expected: a bigger dust burst where the skater falls.
5. Select the Skater, open **Skate State › Surface Response**, untick **Particles** and repeat 2–4.
   - Expected: no particles.
6. Open the **Feature Showcase** sample, take control of `[Surfaces] Skater` (T) and ride across the sand pit, the ice
   patch and the snow slope, landing and turning on each.
   - Expected: sand puffs on the sand (tinted to the sand's colour), nothing on the ice, white spray on the snow.

Headless tests:
- `SkateSurfaceParticlesTest`: a landing, a sharp turn and a bail each emit the surface's preset at the contact
  point; soft landings, missing ground, ice and Particles off emit nothing; the terrain colour tints the dust.
- `MainScenePlayTest.MainScene_ALandingRaisesTheGroundsParticles_ThroughTheRealGroundAndSurfaceQueries`: on the
  saved MainScene with real Bullet physics, a landing raises particles on the ground under the skater.
