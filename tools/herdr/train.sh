#!/usr/bin/env bash
# Sends the local branch `landing` to master, one pull request per batch (TLG-183). See train.py for the commands.
exec python3 -B "$(dirname "${BASH_SOURCE[0]}")/train.py" "$@"
