# GPL-89: Currency system

Status: **approved** 2026-12-19: Q1 per save slot, Q2 `Long` balances, Q3 one asset, Q4 shop in GPL, Q5 the lead files 89c/89e/89f. Slices 89a and 89b are done, except `WalletComponent` (moved to 89e with the inspector). Shop stock has its own `shops` save section and a `.shops` asset (`ShopSet`).

## 1. Goal

A game declares currencies (coins, gems, ...) as data. Entities own wallets, scripts and game code earn and spend
through one API, a shop hook sells things for currency, balances persist per save slot, the HUD shows them, the editor
edits them, and the Feature Showcase demonstrates it. It mirrors achievements (GPL-86), stats (GPL-87) and quests
(GPL-88) so the four share patterns. Quest rewards (`{kind: "currency", id, amount}`) are applied through the
`CurrencyService` by game code, as GPL-88 Q3 decided.

## 2. What exists

| Need | Existing piece |
|---|---|
| Persistence | `GameSaves` + `SaveParticipant`, one section per service (`QuestService`, `StatsSaves`). |
| Events | `EventSystem.publish/subscribe`, `GameplayEvent`. |
| Items and pickup | `InventoryComponent`, `InventorySystem`, `InteractionSystem`. |
| Script API | `ScriptBindings` / `ctx.saves`. |
| Runtime UI | `engine/gameui` widgets, strings under `assets/Data/strings/game/`. |

Missing: currency definitions, wallets, transactions, shop.

## 3. Design

### 3.1 Definitions (`engine/gameplay/currency`)
`CurrencySet` is the `.currencies` asset, one per game. `CurrencyDefinition`: `id`, `nameKey`, `symbolKey`
(optional), `icon` (optional asset), `initial` (starting balance), `min` (default 0, so no debt), `max` (optional cap),
`persistent` (default true; false = reset on new run), `decimals` (0 by default; balances are `Long` in minor units, so
no float drift). Validation: unique non-blank ids, `min <= initial <= max`.

### 3.2 Wallets (`CurrencyService`, `engine.currency`)
Pure Kotlin, owned by `Engine`, no window. The service holds the **player wallet** (a game-global one, per save slot).
Entity wallets (merchants, chests, NPCs) are a `WalletComponent` holding `Map<currencyId, Long>` with the same rules
and the same events, for transfers.
- `balance(id)`, `canAfford(cost)`, `add(id, n, reason)`, `spend(id, n, reason): Boolean`, `set(id, n)`,
  `transfer(from, to, id, n)`, `reset()`.
- A `Cost` is a map `currencyId -> amount`; `spend(cost)` is atomic (all or nothing).
- Add clamps to `max` (overflow reported in the event); spend fails, with no change, when it would go under `min`.
- Events: `CurrencyChanged(currency, old, new, delta, reason)`, `CurrencySpendFailed(currency, needed, have)`.
  Unknown ids warn once and are ignored.

### 3.3 Shops
`ShopDefinition` (`.shop` asset or a `ShopComponent` on the merchant): list of `ShopEntry` (`itemId`, `price: Cost`,
`stock` (-1 = unlimited), `requires` (optional quest/stat gate, as a plain id list), `sellBack` ratio).
`ShopService.buy(shop, entry, qty)` checks stock, spends the cost, adds the item to the buyer's `InventoryComponent`,
and rolls the spend back if the inventory is full. `sell` is the reverse. Events `ShopPurchased`, `ShopSold`. Stock
persists in the `currency` save section.

### 3.4 Persistence
`CurrencyService` is a `SaveParticipant` writing section `currency` (player balances, shop stock, entity wallets by
stable object id). Definitions that changed: unknown ids are dropped, balances re-clamped. An unreadable section loads
as the initial balances. Per save slot.

### 3.5 HUD and shop UI
Runtime-UI `CurrencyWidget` (icon + balance, animates the delta) and a `ShopWidget` (entry list, price, buy button,
gamepad navigation). Strings under `game/hud`, EN+FR.

### 3.6 Script API
`ctx.currency.balance(id)`, `.add(id, n)`, `.spend(id, n)`, `.canAfford(cost)`, `.onChanged { id, old, new -> }`;
`ctx.shop.open(shopId)`, `.buy(...)`. Kotlin script bindings first.

### 3.7 Editor and CLI/MCP (rule 15)
A Currencies window (add, edit, reorder; all edits are `Command`s), a `WalletComponent`/`ShopComponent` inspector, a
play-mode debug panel (add, spend, set, reset), operations `currency.list/add/spend/set/reset` and `shop.list`.
Labels and `.tooltip` keys EN+FR, `component.WalletComponent.*` keys.

### 3.8 Showcase (rule 9)
A Feature Showcase room: coins to pick up (add), a merchant with a shop selling an item for coins (spend, inventory),
the HUD currency widget, strings under `game/showcase`.

## 4. Slices (each at most 50 files, at most 2 domains)

| Slice | Content | Domains |
|---|---|---|
| 89a | Definitions asset + `CurrencyService` + `WalletComponent` + events + save section + unit tests + `Engine.currency` | engine (GPL) |
| 89b | `ShopDefinition`/`ShopService` (buy/sell, stock, rollback) + tests | engine (GPL) |
| 89c | Script API (`ctx.currency`, `ctx.shop`) + tests | scripting (SCR) |
| 89d | `CurrencyWidget`, `ShopWidget`, strings EN/FR | gameplay, gameui (GUI) |
| 89e | Editor window, inspectors, commands, CLI/MCP ops | editor (EDT), cli (CLI) |
| 89f | Feature Showcase room, user docs, AI kit | samples (SMP) |

89b to 89f depend on 89a; 89c and 89d are independent.

## 5. Questions for the lead

- Q1: per save slot (recommended, as achievements and quests) or a global profile?
- Q2: integer minor-unit balances (recommended) or floating point?
- Q3: one `.currencies` asset per game (recommended) or one per currency?
- Q4: shop hook inside GPL (recommended, 89b) or a separate domain?
- Q5: slices 89c/89e/89f belong to other agents: dispatch them through you?
