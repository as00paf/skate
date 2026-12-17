#!/usr/bin/env bash
# Offline tests of build.sh lint --local / --fix (TLG-129, TLG-108) with a fake java. Run: tools/herdr/lint-local.test.sh
set -euo pipefail
exec python3 "$(dirname "${BASH_SOURCE[0]}")/lint_local_test.py" "$@"
