#!/usr/bin/env bash
# Runs the skate-builder queue (TLG-33) in the foreground; herd.sh starts it in the "builder" tab.
#   tools/herdr/builder.sh serve
set -euo pipefail
[[ "${1:-}" == serve ]] || { echo "usage: tools/herdr/builder.sh serve" >&2; exit 2; }
exec python3 "$(dirname "${BASH_SOURCE[0]}")/builder.py" serve
