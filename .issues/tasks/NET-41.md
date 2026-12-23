id: NET-41
title: Online: error codes, chosen player name instead of the computer's user name, renew a refused identity
status: doing
priority: P1
assignee: skate-online
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6. (1) Privacy: the computer's user name is sent to other players as the player name and a joining game cannot set it: never send it by default, and let the script set the name when hosting and joining; (2) net.failed and net.disconnected give English sentences only: add a stable code per cause; (3) a saved online identity that the service refuses (401) is never renewed and is not tied to the service address, so codes and leaderboards stay off: tie it to the address and get a new one on refusal, without losing a valid identity on a temporary error.
- Done when: a test per point; no code path sends the operating system's user name; the kit documents the name, the codes and the renewal.
- From NET-39: the player name defaults to platform.localUserName; the session's join calls accept a name but the script join and joinAddress do not pass one; net.failed and net.disconnected carry only a text.
