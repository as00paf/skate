id: CLI-88
title: A dry run reports image files that are gone afterwards
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (found in CB-27) with --dry-run, scene.capture (and scene.record) with an --out folder inside the project but outside Captures/ reports success and names images that do not exist afterwards: skate op scene.capture . --scene Bluebird --frames 2 --out .work/x --dry-run, then ls .work/x. The same with skate batch --dry-run. Keep the files, as in Captures/ and Builds/, or refuse the folder with a message.
- Done when: a test shows that every file a dry run names exists afterwards, or that the run refuses the folder.
