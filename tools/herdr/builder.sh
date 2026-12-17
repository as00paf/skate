#!/usr/bin/env bash
# Runs the skate-builder queue (TLG-33) in the foreground; herd.sh starts it in the "builder" tab.
#   tools/herdr/builder.sh serve     run the builder
#   tools/herdr/builder.sh restart   (lead) drain: start no new job, let the running ones end, then re-exec the
#                                    serving builder on the builder.py now on disk; the queue is kept (TLG-126)
set -euo pipefail
case "${1:-}" in
  serve) exec python3 "$(dirname "${BASH_SOURCE[0]}")/builder.py" serve ;;
  restart) SKATE_BUILDER_ADMIN=1 exec python3 "$(dirname "${BASH_SOURCE[0]}")/builder.py" restart ;;
  *) echo "usage: tools/herdr/builder.sh serve|restart" >&2; exit 2 ;;
esac
