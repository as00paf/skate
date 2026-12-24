#!/usr/bin/env bash
# Agents land their finished, lead-accepted work on the local branch `landing` (TLG-182). See land.py for the commands.
exec python3 -B "$(dirname "${BASH_SOURCE[0]}")/land.py" "$@"
