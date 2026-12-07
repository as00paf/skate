# AST-56: `MaterialAsset.surface`

A `.skmat` material can name its surface type (REN-44 §3.2), for example `"surface": "plywood"`. A material without
the field is `concrete`. The runtime `Material` carries the value, so a mesh's material reports its surface.

## Scene content

None in this task. Nothing reads the surface yet: the surface registry, queries and debug view come with REN-59, and
the editor picker comes with EDT-136. Those tasks add the visible demo (the surface debug view tints meshes by surface).

## What you can check now

1. Open `assets/Materials/rock.skmat` in a text editor: it has `"surface": "rock"`.
2. In the editor, open any project, select a material in the Project window, change a value and click Apply. Open the
   `.skmat` in a text editor: it now has `"surface": "concrete"` (or the value it had before), and the file still loads.

Automated: `MaterialAssetSurfaceTest` (missing field reads as concrete, JSON and runtime round-trip, shipped rock
material).
