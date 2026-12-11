# Liquid Vault: notes for Claude Code

## Project sky and Sky Atlas (project memory)

This app is drawn in my Obsidian vault Sky Atlas (`/home/yooo/0000/Sky Atlas`) from `sky/map.json` plus a scan of the code. The vault is also my project memory: read `/home/yooo/0000/Sky Atlas/Start here for Claude.md` once.

### At the start of every session
1. Read `/home/yooo/0000/Sky Atlas/Projects/Liquid Vault.md`.
2. Read the 3 newest notes in `/home/yooo/0000/Sky Atlas/Sessions/` for Liquid Vault.
3. Check open ideas and bugs for Liquid Vault in `/home/yooo/0000/Sky Atlas/Ideas/`, and decisions in `/home/yooo/0000/Sky Atlas/Decisions/` that touch the pieces you'll change.

### At the end of every session
1. If Kotlin files were added, removed, renamed or moved, or a part changed what it does: update `sky/map.json` (every Kotlin file in exactly one piece; one plain sentence per `what`; right level 0 Android system, 1 data, 2 logic, 3 screens; right district; update `features` if a path changed).
2. Run `fish -c sky-sync`. It stops with exit code 2 and names any file without a piece: fix the map and run it again.
3. Write `/home/yooo/0000/Sky Atlas/Sessions/YYYY-MM-DD Liquid Vault <short title>.md` from `/home/yooo/0000/Sky Atlas/Templates/Session.md`: what changed, why, `pieces:` with the piece names you touched, and `next:`. Short, plain sentences.
4. Mark finished ideas or bugs `status: done`; add new ones you noticed; add a note in `Decisions/` for any real choice.
5. Never add a wrong-way link (a lower level using a higher one) without asking me first.
