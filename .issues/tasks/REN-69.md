id: REN-69
title: macOS: core profile and forward-compat GLFW hints in Window.kt
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from AST-30) Window.kt sets GLFW_OPENGL_PROFILE=GLFW_OPENGL_CORE_PROFILE and GLFW_OPENGL_FORWARD_COMPAT=true on macOS so a macOS export can open its window.
- Done when: a unit test shows the hints are set when the OS is macOS and unchanged elsewhere; render tests green.
