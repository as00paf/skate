#!/bin/sh
# Links skate, skate-mcp and skate-editor from this folder (the Skate install's bin) into ~/.local/bin, so they run
# from any folder and a game's .mcp.json starts skate-mcp by name. Run it again after moving the install.
# SKATE_LINK_DIR overrides the target folder.
set -e
bin=$(cd "$(dirname "$0")" && pwd)
target=${SKATE_LINK_DIR:-$HOME/.local/bin}
mkdir -p "$target"
for name in skate skate-mcp skate-editor; do
    chmod +x "$bin/$name"
    ln -sf "$bin/$name" "$target/$name"
done
echo "Linked skate, skate-mcp and skate-editor into $target"
case ":$PATH:" in
    *":$target:"*) ;;
    *) echo "$target is not on your PATH: add it in your shell profile, e.g. export PATH=\"$target:\$PATH\"" ;;
esac
