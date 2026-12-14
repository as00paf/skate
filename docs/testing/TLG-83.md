# TLG-83: herd.sh starts missing agents like the running herd

Automated: `tools/herdr/herd-setup.test.sh` (stub herdr, no real agents started) must end with
`all herd setup checks passed`.

Manual check on the live herd (safe: it starts nothing new when every agent runs):

1. With the herd running, run `tools/herdr/herd.sh --no-start` from the main checkout.
2. The first line reads `workspace skate (…), kind=claude (running herd), worktrees=1 (running herd)`, and every
   agent is listed as `already running`.
3. Optional, to see a missing agent start: stop one domain agent (for example close the `skate-qa` workspace in
   herdr), then run `tools/herdr/herd.sh qa`. It reopens `../skate-worktrees/qa` on branch `agents/qa` as its own
   workspace and starts `skate-qa` with `--kind claude`; no new tab appears in the main `skate` workspace.
4. `tools/herdr/herd.sh --builder-only` prints `skate-builder already running` (or starts it in a `builder` tab) and
   starts no agent.
