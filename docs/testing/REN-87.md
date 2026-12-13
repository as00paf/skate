# REN-87: scatter prefab caps keep the items nearest the camera

A scatter rule with a prefab and a **Max Entities** cap used to keep the items with the lowest random value among the
loaded terrain chunks. Loading a new chunk while walking could therefore remove a crate standing next to the player
and spawn one far away. The cap now keeps the items nearest the camera. Distance ties fall back to the old random
order. Without a camera (a headless server), it keeps the old behaviour.

**Before you start:** create a project from the **Big Island** sample. Each biome scatters up to 16 crates over the
whole island, so the cap is always full.

1. Open the Big Island scene and press Play.
   - Expected: the crates you can see are around you. Before the fix they were spread over the whole loaded area,
     mostly far away.
2. Walk or fly up to a crate and stop next to it. Look around slowly, then move a few metres so new terrain loads in
   the distance.
   - Expected: the crate next to you stays. It never disappears while new chunks load in the distance.
3. Travel a few hundred metres across the island.
   - Expected: crates far behind you disappear and new ones appear around your new position, close to you first.
4. In the Feature Showcase, open the Terrain area (crate rule capped at 8) and fly from one side of it to the other.
   - Expected: the 8 crates follow the camera; the ones nearest you never vanish.

## Covered by tests

`TerrainScatterEntitySystemTest.LoadingAFarChunkAtTheCap_NeverDespawnsAnItemNearTheCamera` puts the camera on a
corner item. It unloads and reloads every chunk outside a 12 m radius at the cap. It checks that the 35 items within
12 m keep their entities each time. With the old random ranking, only 5 of them spawned.
