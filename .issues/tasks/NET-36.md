id: NET-36
title: docs/online-service.md: don't export SKATE_ONLINE_URL for the live service
status: doing
priority: P2
assignee: skate-online
deps: CLI-47
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CLI-47) headless runs take their service URL from SKATE_ONLINE_URL, so the doc's admin snippets that export it for the live service make a later skate run / skate test in that shell talk to the live service: use a different variable (e.g. SKATE_SERVICE_URL) in the admin snippets and say why.
- Done when: no doc snippet exports SKATE_ONLINE_URL for the live service.
