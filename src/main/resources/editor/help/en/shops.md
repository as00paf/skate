# Shops

The Shops window edits the game's shops, saved in `Assets/Data/game.shops` (one file per game). Open it from **View > Windows > Project > Shops**.

**Add Shop** adds a shop, whose **Id** you can change, and **Add Entry** an item for sale. An entry has an item id, a **Price** written as `coin=5, gem=1` (currency ids from the Currencies window), a **Stock** (-1 is unlimited) and a **Sell-back** share, from 0 to 1, of the price given back when the player sells the item. **Up**, **Down** and **Remove** reorder and delete shops. Each edit is **one step you can undo** with Ctrl+Z. An invalid set (repeated ids, an empty or negative price, a sell-back outside 0 to 1) is refused and the reason is logged.

Shop widgets in scenes and prefabs follow a change of the shop's **Id**. Scripts do not: the console names those that still use the old id.

## From the command line

The same actions exist as operations for the CLI and MCP: `shop.list`, `shop.define` and `shop.rename`.
