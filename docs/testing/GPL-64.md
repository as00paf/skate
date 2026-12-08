# GPL-64: open containers and move items between two inventories

This task adds the gameplay half of containers. The screen that shows the two inventories side by side is runtime UI
work for GUI (requested separately), so **there is nothing to see in Play yet**: the Feature Showcase chest is not made
openable until that screen exists, so that F on it does not do nothing.

What exists now:

- **Open action:** an object with an **Interactable** whose **Action Id** is `open` and an **Inventory** is a
  container. Pressing **F** on it (when the character under control has an inventory) publishes `ContainerOpened`
  (opener, container), for the screen to open on.
- **Transfer request:** `InventoryRequest.Transfer(owner, slot, to, count)` moves items from one inventory to another,
  both ways (take from the chest, put into it). Coins and other stackable items top up stacks; an item with durability
  keeps its wear and needs an empty slot. What does not fit stays where it was, and `InventoryFull` is published for
  the receiving inventory. An empty slot or a target without an inventory is refused (`InventoryRefused`).

## Steps

None by hand until the GUI screen is in. Headless tests: `ContainerTransferTest`:
- F opens the chest, the coins go to the player and the player's board goes into the chest, and both inventories
  update;
- partial transfers, events, and what does not fit;
- refusals;
- `Inventory.transferTo` rules.
