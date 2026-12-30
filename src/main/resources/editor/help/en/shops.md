# Shops

The Shops window edits the game's shops, saved in `Assets/Data/game.shops` (one file per game). Open it from **View > Windows > Project > Shops**.

**Add Shop** adds a shop, whose **Id** you can change, and **Add Entry** an item for sale. An entry has an item id, a **Price** written as `coin=5, gem=1` (currency ids from the Currencies window), both with an arrow that lists what the project has, a **Stock** (-1 is unlimited) and a **Sell-back** share, from 0 to 1, of the price given back when the player sells the item. **Up**, **Down** and **Remove** reorder and delete shops. Each edit is **one step you can undo** with Ctrl+Z. A value that cannot be used is not saved: a yellow line under the field says why, until your next valid edit. Refused values are a repeated id, an item or a currency that does not exist, an empty or negative price, a stock below -1 and a sell-back outside 0 to 1. An entry whose item or currency was deleted later also gets a yellow line.

A shop needs a currency before **Add Entry** works. From the command line too, define the currencies before the shops.

Shop widgets in scenes and prefabs follow a change of the shop's **Id**. Scripts do not: the console names those that still use the old id.

## Write the texts

The **Text** field under a key holds what the player reads, in the game's current language. While a key has no text, a yellow line says that the player sees `!!key!!`: write the text there. It is saved at once in `Assets/strings.properties`, or in `strings_fr.properties` when the game is in French and that file exists. You can undo it with Ctrl+Z.

## From the command line

The same actions exist as operations for the CLI and MCP: `shop.list`, `shop.define` and `shop.rename`. `text.list` lists these texts and those that are missing, and `text.set` writes one.
