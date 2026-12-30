# GUI-75: an exported game has its text before the first scene opens

1. Create a Feature Showcase project (File > New Project, template Feature Showcase). In Project Settings, add French to
   the languages of the exported game, then save.
2. Export it for Windows (File > Export) and start the exported game.
3. In the Demo areas list, open Systems and click Currency. The shop panel shows the balance in Coins and one row for the
   Hat with its price in Coins. No text shows as `!!key!!`.
4. Press Esc, change Language to French, then press Esc again. The row reads Chapeau, with its price in Pièces.
5. Quit and start the game again, then open Currency. It is still in French: the saved language wins.

Missing keys are warnings, which the game's console does not print. To list them, run
`skate op project.play <project> --seconds 10`: `warnings` holds no `Missing string key` line.

## Checked by the agent

- Before the fix, `project.play` of the showcase warned about `showcase.currency.coins` and `shop.price`; after it, no
  warning. With the shop panel forced open, an export that starts in French shows "Chapeau - 5 Pièces", and one whose
  saved language is English shows "Hat - 5 Coins".
- `PackedGameDataTest` (text in the saved language while the first scene opens), `CurrencyUiTest` (rows follow the items
  and the language), `FirstSceneTest` (Android attaches the settings, then calls the same `openPacked`).

Not run by the agent: steps 3 to 5 by hand (the click and the pause menu's Language row), the game on an Android device,
and the dedicated server.
