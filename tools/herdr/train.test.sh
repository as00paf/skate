#!/usr/bin/env bash
# Offline tests of train.sh (TLG-183) with a fake gh and a local origin. Run: tools/herdr/train.test.sh
set -euo pipefail
exec python3 -B "$(dirname "${BASH_SOURCE[0]}")/train_test.py" "$@"
