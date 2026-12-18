id: NET-35
title: render.yaml and docs: client IP from CF-Connecting-IP (checked on the live service)
status: doing
priority: P1
assignee: skate-online
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (human + lead, 2026-12-18, live https://skate-online.onrender.com) X-Forwarded-For with TRUSTED_PROXY_HOPS 1 or 2 gave internal 10.x addresses, True-Client-IP gave ::1 (not sent), CLIENT_IP_HEADER=CF-Connecting-IP with TRUSTED_PROXY_HOPS=1 gives the real public IP; a client-set CF-Connecting-IP is refused by Cloudflare (error 1000) and a forged X-Forwarded-For is ignored. Put CLIENT_IP_HEADER=CF-Connecting-IP (and TRUSTED_PROXY_HOPS=1) in render.yaml envVars as plain values; rewrite docs/online-service.md 'Client address' as verified, drop the trial-and-error list; make CF-Connecting-IP the service default only if it stays safe outside Render (otherwise keep X-Forwarded-For as code default).
- Done when: render.yaml carries the setting, doc states the verified behaviour, service tests green.
