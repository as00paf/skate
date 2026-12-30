# Currencies

The Currencies window edits the game's currencies, saved in `Assets/Data/game.currencies` (one file per game). Open it from **View > Windows > Project > Currencies**.

## Edit currencies

**Add Currency** adds one. Open a currency to set its **Id**, its name and symbol keys (strings keys, translated by your game), its **Initial**, **Min** and **Max** balance, its **Decimals** and whether it is **Persistent** (kept in saves). **Up**, **Down** and **Remove** reorder and delete currencies. Each edit is **one step you can undo** with Ctrl+Z. A value that cannot be used is not saved: a yellow line under the field says why, until your next valid edit. Refused values are a blank or repeated id, an amount that is not a whole number, an initial balance outside min and max, and decimals outside 0 to 9.

Shop prices and **Wallet** components in scenes and prefabs follow a change of the **Id**. Scripts do not: the console names those that still use the old id.

## Try a balance

**+10**, **-10** and **Reset** change the player's balance as game code would; **Reset All** puts every balance back to its initial value. These are undoable too.

## Wallets

A **Wallet** component on any object, such as a merchant or a chest, holds that object's balance of each currency. Edit it in the Properties window.

## From the command line

The same actions exist as operations for the CLI and MCP: `currency.list`, `currency.define`, `currency.rename`, `currency.add`, `currency.spend`, `currency.set` and `currency.reset`.
