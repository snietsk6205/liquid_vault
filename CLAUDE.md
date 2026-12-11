# Liquid Vault: notes for Claude Code

## Project sky (keep the map current)

This app is drawn in my Obsidian vault Sky Atlas from `sky/map.json` plus a scan of the code.

At the end of every session that adds, removes, renames or moves a Kotlin file, or changes what a part of the app does:
1. Update `sky/map.json`: every Kotlin file belongs to exactly one piece; keep each piece's `what` to one plain sentence; put new pieces in the right level (0 Android system, 1 data, 2 logic, 3 screens) and district; update `features` if a feature's path changed.
2. Run `~/Projects/project-sky/tools/sky-sync.sh . sky/map.json "Liquid Vault" "$HOME/0000/Sky Atlas"` (or `sky-sync` from fish, anywhere). It stops with exit code 2 and names any file that has no piece: fix the map and run it again.
3. Never add a new wrong-way link (a lower level using a higher one). If a change needs one, tell me first.
