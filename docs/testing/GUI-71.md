# GUI-71: outline and drop shadow on UI text

A UI Text has five new fields: **Outline color**, **Outline width**, **Shadow color**, **Shadow x** and **Shadow y**.
Width 0 draws no outline, and offsets of 0 draw no shadow: both are off in a new text, which then draws exactly what it
drew before. The font limits the outline to about a tenth of the font size; a larger **Spread** in the font's import
settings allows more. The text colour's alpha fades the outline and the shadow with the letters. While a text is partly
transparent, its outline shows through the letters a little.

## Steps

1. Create a project from the **Feature Showcase** template. In the blue panel at the bottom right, between "Formatted
   text: 42" and **Button**, the line **Outline and shadow** lies half on white and half on black. The white letters
   have a blue edge and read on both halves. On the white half, a grey shadow falls to the right and below.
2. In the Hierarchy open `[UI] Canvas` > `WidgetPanel` > `OutlinedText` and select `OutlinedLabel`.
3. In its UI Text, set **Outline width** to 0: the edge goes, and the letters disappear on the white half except for
   their shadow. Undo: the edge comes back.
4. Set **Shadow x** and **Shadow y** to 0: the shadow goes. Undo twice.
5. Drag **Outline width** far up: the edge stops growing between 4 and 5 units and never shows parts of other letters.
6. Change **Outline color** and **Shadow color**: the text follows.
7. Save, reopen the project: the values are kept. Press Play: the text looks the same.
8. Exported game, on OpenGL, Vulkan and Android: the panel shows the same line.

## Scripts, CLI and MCP

- `UiText` in Kotlin (`ScriptUiText`), Lua and TypeScript has `outlineColor`, `outlineWidth`, `shadowColor`, `shadowX`
  and `shadowY`.
- `component.set` sets the same fields:
  `{"component": "UITextComponent", "fields": {"outlineWidth": 3.0, "shadowX": 2.0, "shadowY": 2.0}}`.

## Run by the agent

- `OutlinedTextParityGpuTest` on OpenGL, GL ES 3.2 (desktop driver) and Vulkan: text of 14 to 72 units on white and on
  black, and the Showcase line. The three backends drew the same pixels; captures in `build/gui71`.
- `UiTextEdgeTest`: the drawing order, the fade, the limit, and that a text with both off records the same quads as before.
- `ScriptUiTextTest`: the fields from Kotlin, Lua and TypeScript.

Not run by the agent: the inspector clicks of steps 2 to 7, an exported game and an Android device.
