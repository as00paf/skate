id: PHY-73
title: Jolt native blocked by Windows Smart App Control: find a workaround
status: doing
priority: P1
assignee: skate-physics
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (human 2026-12-17) Smart App Control is On on the dev PC and blocks jolt-jni's unsigned Windows DLL (OpenJDK blocked repeatedly; ConcurrentNativeLoadTest failed in TLG-120). The human points at https://stephengold.github.io/jolt-jni-docs/jolt-jni-en/English/add.html (JSnapLoader, LoadingCriterion.CLEAN_EXTRACTION, DirectoryPath.USER_DIR). Investigate: does the extraction criterion or location change SAC's verdict; is any jolt-jni Windows artifact signed or reputation-known (Debug/Release, Sp/Dp, versions); can the DLL be loaded another way SAC accepts; what Bullet's libbulletjme DLL does differently (it is not blocked). Measure on this PC (Get-WinEvent Microsoft-Windows-CodeIntegrity/Operational for block events). Do not disable SAC. Report options with evidence; code a fix only if one works.
- Done when: the findings (what was tried, CodeIntegrity events before/after) are in docs/design/<ID>.md and either Jolt loads on this PC with SAC on, or the note recommends signing or dropping Jolt with the evidence.
