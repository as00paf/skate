id: NET-23
title: NET-22e: Skate online service (Ktor, Postgres, leaderboards, join codes, render.yaml)
status: doing
priority: P1
assignee: skate-online
deps: TLG-140
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: slice 22e of docs/design/NET-22.md §9 (approved 2026-12-17). Human: render.com free tier for a trial (the service sleeps after 15 min idle and the free Postgres is deleted after 30 days): document both in docs/online-service.md and make the setup steps clear; the human creates the Blueprint and holds ADMIN_TOKEN.
- Done when: service routes tested in-process with MemoryStore and against Postgres in a container if the builder allows, Dockerfile builds, render.yaml and docs/online-service.md written.
- TLG-140: add the service's dependencies, application and Dockerfile to the existing services/online/build.gradle.kts (no new build file), replace BuildSmokeTest with real tests; settings.gradle.kts refers to docs/online-service.md, which this task writes. Build lane: build.sh test --module services:online.
