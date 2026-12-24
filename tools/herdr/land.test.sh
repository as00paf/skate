#!/usr/bin/env bash
# Offline tests of land.sh (TLG-182) in scratch repositories with a fake build.sh. Run: tools/herdr/land.test.sh
set -euo pipefail
exec python3 -B "$(dirname "${BASH_SOURCE[0]}")/land_test.py" "$@"
