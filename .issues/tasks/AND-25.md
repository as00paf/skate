id: AND-25
title: Device check: ACES default shader links and draws on the GL ES 3.0 tier
status: blocked
priority: P2
assignee: skate-android
deps: REN-105
note: device check waits until 21:15 (human using the phone); left: ToneCurveFpsTest on the Pixel 8 Pro; emulator GL ES 3.0 check passed
created: 2026-12-15
updated: 2026-12-15
---
- Do: (REN-105 NEEDS AND) run build.sh android device (emulator, or the Pixel 8 Pro at 10.0.0.249:34159) to confirm the default 3D shader with ACES links and draws on GL ES.
- Done when: the device lane passes and a screenshot shows the new curve.
