#!/usr/bin/env bash
# Offline tests of skate-builder (TLG-33) with a fake Gradle. Needs python3 and git. Run: tools/herdr/builder.test.sh
set -euo pipefail
exec python3 "$(dirname "${BASH_SOURCE[0]}")/builder_test.py" "$@"
