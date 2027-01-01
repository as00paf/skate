id: CLI-83
title: Captures ignore graphics settings saved before the session
status: doing
priority: P3
assignee: skate-cli
deps: CLI-81
note: 
created: 2026-12-25
updated: 2027-01-01
---
- Do: found in CLI-81. scene.capture renders at MEDIUM whatever quality the project saved; new projects are HIGH. Applying the saved settings moved the Showcase overview shot by 0.545 percent, so image baselines change, users' own included. Needs the human's decision first: recommended by the lead: captures keep a fixed quality unless the capture asks for the project's, so baselines stay stable.
- Done when: the human has decided; the chosen behaviour is tested and written in the skate-testing skill.
- Human, 2026-12-31: captures stay on MEDIUM, with an option for the project's own quality.
