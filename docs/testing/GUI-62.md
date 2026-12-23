# GUI-62: line breaks in UI text

`\n` in a strings file (or `\r\n`) starts a new line in every UI text. Long text still does not wrap by itself.

## In the Feature Showcase

1. Create a new project from the **Feature Showcase** template and open it. A showcase made before this change has the old
   three hint objects.
2. Press **Play**. Top right, click **Screen ratios**. In the panel in the middle of the screen, the hint under the title
   is one text of three lines, each centred on its own, with no `?` in it.
3. Open the pause menu (**Esc**) and switch the language to French: the hint is three centred lines again.
4. Stop.

## Alignment

1. In the project's `Assets/strings.properties`, add:

   ```properties
   test.lines=First line\nShort\nThe widest line of the three
   ```

2. Right-click in the viewport › **UI** › **Text**. In the Properties, set **Width** to 700, **Height** to 200 and its
   **Key** to `test.lines`. Three lines show, without a `?`.
3. Set **Align x** to 0, 0.5 and 1: every line starts at the left edge, is centred, then ends at the right
   edge.
4. Set **Align y** to 0, 0.5 and 1: the three lines move together to the top, the middle and the bottom.
5. Right-click › **UI** › **Button**, height 150, **Label key** `test.lines`: the three lines are centred in the button.

## A text field stays on one line

1. Right-click › **UI** › **Text Input**, press **Play**, click the field and type `one`, **Enter**, `two`: the field
   shows `onetwo` on one line.
