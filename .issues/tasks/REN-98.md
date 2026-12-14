id: REN-98
title: shader_3d_default.glsl links within 224 fragment uniform vectors (GL ES 3.0 minimum)
status: doing
priority: P1
assignee: skate-render
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-18 NEEDS REN) on SwiftShader (GL_MAX_FRAGMENT_UNIFORM_VECTORS 261) the default 3D shader fails to link, so android-smoke's ShowcasePlayerTest and ExportedApkTest cannot render (run 49382991552). Move uLocalShadowMatrices[18] and uCascadeMatrices[4] (or similar) into a std140 uniform block, on GL and GL ES.
- Done when: a test asserts the default 3D shader's fragment uniform vector count is <= 224 on both backends; render tests pass on GL and GL ES.
