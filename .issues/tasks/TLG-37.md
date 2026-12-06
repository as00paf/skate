id: TLG-37
title: TLG-33 slice 2b: integrate.sh on build.sh full, sync-agents guard, --rhi/--ci, JFR profiling
status: doing
priority: P1
assignee: skate-tooling
deps: TLG-33
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (docs/design/TLG-33.md §11 slice 2b; hand-off /tmp/skate-tooling-TLG-33-slice2.md part 4) integrate.sh runs tools/herdr/build.sh full with its wait-on-75 loop and prints the totals (drop the SKIP_TESTS workaround from the integrate-round skill afterwards: tell the lead); sync-agents.sh refuses an agent file whose Build & test still runs gradlew or lacks tools/herdr/build.sh; build.sh gets --rhi vulkan|gl and --ci forwarded to the test JVM as SKATE_RHI/CI and part of the request key; a way to run the JFR profiling that skate-qa.agent.md (slow-test rule) does through direct gradlew today, e.g. a build.sh --profile option. Include TLG-36 (integrate.sh --git-common-dir) if convenient.
- Done when: integrate.sh uses the builder; the sync guard fails on a planted gradlew block; build.sh --rhi vulkan reaches VulkanDevice.selected in a test; QA has a builder path for JFR; builder tests green. Then the lead switches skate-vulkan.agent.md (hand-off part 1c).
