# SMP-70: a script changes a world text sign in the Showcase

The **World text** area of the Feature Showcase has a second dark board above `Fixed sign`. Its text, `[World text] Script
sign`, is changed by `Assets/Scripts/ShowcaseSign.lua` every 2 seconds: a string key with a number (green), then plain
text (yellow).

## Steps

Follow *Manual check: the sign* in [SCR-68.md](SCR-68.md).

## Automated (run by the agent)

- `ShowcaseSignsTest`: the script's first four changes (text, args and colour), and the sign fits its board in English
  and French.
- `Scenarios/areas/worldtext.scenario.json`: 5 seconds of the scene, no error.
- Two captures of the area, at 1 s and 2.8 s: `Count 1` in green, then `2 s` in yellow.

## Images that change

`Scenarios/shots/overview` and the OpenGL/Vulkan `showcase-worldtext` view hold the new board.

## Not run by the agent

The language switch in a window, the inspector steps and the optional part of SCR-68.
