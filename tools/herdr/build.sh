#!/usr/bin/env bash
# Herd agents build and test through this command, never with gradlew directly (TLG-33). See builder.py for verbs.
exec python3 "$(dirname "${BASH_SOURCE[0]}")/builder.py" "$@"
