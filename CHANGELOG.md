# Changelog

All notable changes to Liquid Vault, newest first. Each version's section is also its release notes on GitHub.

## 0.7.0 — 2026-12-25

*The Vault speaks up: refused apps ask you, folders keep a twin, any app can send files in, and Pause freezes the background.*

### Added
- **Refused apps ask**: when your access rules stop an app, Home and Access rules show it, with what it wanted and
  **Allow reading**, **Allow changes**, **Not now** or **Never**. It comes as a notification too, if you let it
  (Settings › Vault and shell › When an app is refused). An app that wants the Locked folder never gets in with one
  tap: its rule opens instead.
- **Twin folders**: hold a folder in Files, choose **Keep a twin…**, and later bring its twin on the other side up to
  date in one tap. Only new and newer files are copied. Nothing is deleted: a file that gets a newer version stays
  beside it as "name (before 25 Dec)".
- **Send to the Vault**: Share a file from any app, choose **Send to the Vault**, tap a folder. The folders you used
  last come first, and the Locked folder takes files without being opened.
- **Several apps at once**: hold an app in Apps, tap the others, then **Copy to the Vault**, **Freeze** or
  **Unfreeze**. Where Android asks about each app, the next one comes when you have answered.
- **The wave**: Pause sends a ring out from your finger and the background turns cold behind it; Resume brings the
  colour back. Settings › Motion and feel turns it off.
- **Quick Settings tile** and **shortcuts** on the app's icon: pause or resume, lock, Files, Twin folders.
- **A door for Liquid Launcher**: it can see, pause, resume and lock the Vault. The launcher does not use it yet.

### Changed
- **Reports hide file and folder names** (•••). Settings › Files › File names in reports puts them back.
- Liquid glass no longer blurs the wallpaper-colours background, which is soft already. It should cost less; the next
  report's Smoothness lines will tell.

### Fixed
- An import that stops half way no longer leaves half a file behind.

## 0.6.0 — 2026-12-04

*The pills: a small pill at the top, a floating pill under your thumb, and menus that open where you hold.*

### Added
- **Home's bottom pill is yours**: hold it, and its buttons wiggle; drag one along to move it, tap its − to take it
  off, or add one from the tray: **Files, Apps, Pause or resume, Lock now, My apps, Rules, VPN, Settings, Checks**
  (two to five). Names under the buttons on or off, and the pill wide, or narrow on the left or the right for one
  hand. **Done** ends it.
- **The top pills show what you choose**: hold Home's top pill to show or hide whether the Vault is running, its
  lock, the shell and how many Vault apps it has; hold Files' top pill for how many items and the free space.
- **Settings › Pills**: Home's buttons and what the top pills show, in one page.
- **Files**: the **+** beside the bottom pill makes a **New folder** or **Imports files** (Android's picker) into the
  folder you are in; **⋯** has the order, Show hidden files, Select all, New folder and Read it again; tap where you
  are in the top pill to jump to a folder above; **pull down** to read the folder again.

### Changed
- **Home**: the big "Liquid Vault" heading is gone. A small pill at the top says whether the Vault is running,
  whether it is locked and whether the shell is connected, with the **gear** (Settings) beside it; the buttons float
  in a pill under your thumb. Whatever you take off the pill stays on Home: Files as a row, Pause and Lock now on the
  Vault's card.
- **Files**: the top is one small pill: Back, where you are, how many items. **Personal, Vault, Locked and Raw** are
  icons in the bottom pill, the one you are in with its name. **Tapping a file opens it** in its usual app (hold it
  and choose Open with… for another app).
- **Holding a file or folder** lifts it and opens its menu right where you hold: Open with…, Share, Copy to…,
  Move to…, Rename, Select and Delete. While you select, the top pill counts and the bottom pill has Copy, Move,
  Share, Rename and Delete.
- **Apps** and **Access rules**: the search is the top pill; the bottom pill switches between the Vault's apps and
  yours, with how many each side has.
- Lists scroll under the pills and fade out at their edges; the pills float.
- Diagnostics › Smoothness: each line also says which glass and background were on.

### Fixed
- Right after **Resume**, Liquid Vault no longer logs "could not list the Vault's apps: … Unknown authority": it
  waits a few seconds for the Vault to be fully back.

## 0.5.0 — 2026-12-04

*Phase 4: the design. Liquid Vault looks and moves like Liquid Launcher, and every option is in one Settings.*

### Added
- **Settings, rebuilt** (Home › More › Settings): five pages on coloured tiles, **Look**, **Motion and feel**,
  **Files**, **Vault and shell** and **Backup**. A dot marks what you changed, with **Reset** beside it;
  **Recently changed** is at the top; the **search** floats in glass at the bottom and forgives a typo.
- **Look**, with a live preview: **Background**, your wallpaper's colours (they follow your wallpaper), a picture of
  yours (blurred and dimmed as you like) or plain; **Glass**, Liquid (bends and blurs), Frosted or Tinted;
  **Light or dark**, like the phone, light or dark; **A colour per side**, the Vault purple and your side blue.
- **Motion and feel**: **Feel** (Calm, Liquid, Lively), **Speed** and **Haptics**, with a drop to try them on.
- **Files** options: **Show hidden files**, **Order** (name, newest first, largest first), and when **the Locked
  folder locks** (when you leave, or 1 or 5 minutes after).
- **Backup**: your settings and access rules in one file; **Restore** (you type REPLACE first); **Copy the settings
  as text**. Rules backups from 0.3.0 and 0.4.0 restore here too. **Reset every setting** (you type RESET first).
- **Diagnostics › Smoothness**: the frame meter's lines, per screen: frames drawn, late frames and where the time
  went.

### Changed
- **Home is thumb-first**: what the Vault and the shell are doing at the top, the places in the middle, and a glass
  bar at the bottom with **Files**, **Apps**, **Pause/Resume** and **Lock now**. The buttons squash under your finger.
- Every screen sits on Liquid Vault's own background, a little see-through over it. Pages slide in with their tile
  flying into the heading, and rows arrive one after another.
- **Files** hides names that start with a dot unless you turn on Show hidden files; what you can do with a selection
  is in a glass bar at the bottom.
- The boot options are in Settings › Vault and shell now; what you set in 0.2.0 is kept.
- Choice buttons with a long name (Wallpaper colours, 5 minutes after) take the room they need instead of being cut
  off on a narrow phone.

## 0.4.0 — 2026-12-04

*Phase 3: the file manager and the Locked folder.*

### Added
- **Files** (Home › Files): your personal files, the Vault's, the **Locked folder** and **Raw** paths, in one place.
  Tap a folder to open it, a file for what you can do with it; a long press selects several.
  - **Open with…** and **Share**: only the app you pick gets the file (a link that lasts a day).
  - **Copy to…** and **Move to…** any folder of any of the four places. It keeps going if you leave the app (a
    notification shows how far it is and has **Cancel**). Nothing is overwritten: a taken name becomes "name (1)";
    a moved file leaves its old place only once its copy is complete.
  - **New folder**, **Rename**, **Delete** (you type DELETE first; nothing goes to a bin).
- **The Locked folder**: a folder no other app can see, not even one with All files access. It opens after your
  fingerprint, face or phone PIN, and locks again when you leave Liquid Vault.
- **Raw** (with Shevery running): folders no app may reach, such as Android/data. Type a path, list it, copy files in
  and out.
- **Access rules › The Locked folder**: give an app access to it (read-only, or able to change it); it then sees a
  "Liquid Vault · Locked folder" place in its file picker. No app has it unless you give it.

### Changed
- The report's access log is summed up per app, and allowed bridge calls no longer fill the debug log (a file
  manager reading a folder pushed everything else out of 0.3.0's report).

## 0.3.0 — 2026-11-27

*Phase 2: access rules. You decide, app by app and side by side, which files each app may reach.*

### Added
- **Access rules** (Home › Access rules). For each app, on each side:
  - **its own files** on its side: *Android decides*, *No files*, *Photos and media* or *All files* (in the Vault set
    by Liquid Vault as the Vault's owner; on the personal side through the shell, waiting for it when it is off). The
    page says what the app asks for; Android gives *All files* only to apps that ask for it;
  - **the other side's files**: *None*, *Folders* you choose, or *All*, read-only or **Can change files**. Apps reach
    them only through the **Liquid Vault** place of the file picker: personal apps see *Vault files*, Vault apps see
    *Personal files*, each just what its rule allows.
  - **Presets** in one tap: No files, Media only, Photos across, File manager, Android decides.
- **Access log**: every use of the bridge, allowed or refused, from both sides, with a *Refused* filter.
- **Back up** the rules to a file and **restore** them (you type REPLACE first).

### Fixed
- **Copying an app you downloaded into the Vault without the shell** (0.2.0, step 12: "Package … not found for user 0").
- The report's debug log keeps what happened before a restart, and errors stand out with "!".

### Changed
- The file picker's Work tab is closed for good: it showed personal apps every Vault file, past any rule. Diagnostics
  B1 (bridge A) is retired.
- The Vault's setup goes to version 3 by itself when the Vault copy starts (the Work tab closed; Liquid Vault may read
  the Vault's files, to share them through the bridge).

## 0.2.0 — 2026-11-26

*Phase 1: the Vault's core. Liquid Vault opens on a real Home screen; Diagnostics moved under More.*

### Added
- **Home**: the Vault (running or paused, how many apps, whether it has a lock of its own) with **Pause**,
  **Resume** and **Lock now**; your apps; the shell (Shevery) and the actions waiting for it; and under **More**:
  VPN, the Vault's lock, Settings, Diagnostics, What's new and Destroy the Vault.
- **Apps**: a **Vault** tab and a **Personal** tab with search. Tap an app for what you can do with it:
  - Vault apps: **Open**, **Freeze** (gone from your apps until you unfreeze it; its data stays), **Suspend** (its
    icon stays grey and it cannot open), **App info**, **Remove from the Vault** (you type REMOVE first).
  - Personal apps: **Copy into the Vault** (silently with the shell when it can reach the Vault; built-in apps are
    switched on without copying; otherwise Android asks you once), **Freeze** (the shell turns the app off: it
    leaves your apps and cannot run, its data stays; Android's Settings lists it as disabled), **Suspend**.
- **Actions that wait for the shell**: freezing or suspending a personal app needs Shevery. When it is off, the
  action waits (Home shows it) and happens by itself as soon as Shevery starts. Doing the opposite meanwhile cancels it.
- **The Vault's lock**: give the Vault a lock of its own (Android's screen opens in the Vault), and **Lock now**.
- **VPN**: an always-on VPN for the Vault's apps only (a VPN app installed in the Vault), with an option to block their
  internet while it is not connected; your normal apps' VPN in Android's settings.
- **Settings**: show Liquid Vault's own copy in the Work tab; at boot, turn wireless debugging on (after a one-time
  adb permission) and remind you to start Shevery.
- **What's new** shows this list in the app.

### Changed
- Liquid Vault's own copy inside the Vault no longer has an icon in the Work tab (you control everything from the
  personal side). Settings brings it back.
- Diagnostics: F6/F7 are gone (F4/F5 showed the owner does it without the shell), and F4/F5 count only what app-ops
  really control on your phone (All files and a test switch); storage and photos are controlled by permissions (F1/F2).
- The Vault copy notes whether Android keeps the shell out of the Vault ("no debugging features") every time it starts.

## 0.1.1 — 2026-11-25

*Fixes for the Phase 0 phone test (what each result meant: `DECISIONS.md` D25–D36).*

### Added
- **P2 Shell access to the Vault.** C2 failed because the Vault has Android's restriction "no debugging features", which
  makes Android refuse every shell command (adb, Shevery) aimed at the Vault. In the Vault copy, P2 shows whether it is
  on and who set it, **Let the shell in** lifts it as the Vault's owner, and **Undo** puts it back. In the personal
  copy, P2 checks with the shell whether the shell reaches the Vault and where the restriction comes from.
- "Choose a Vault app" says what each app asks for, and which storage checks it can show.

### Changed
- **F4–F7 (app-ops)** read every app-op right after the change and again one second later, try a test app-op that is
  tied to no permission, and count only the app-ops that really control something: Android keeps the app-ops of the
  permissions an app asks for in step with those permissions, so changing them alone does nothing. No more "does it see
  your files?" question for these four; **Undo** puts back what was there before the first change (now also for F4/F5).
- **F1/F2** refuse an app that cannot show the result (built for Android 13 or newer and asking for no photo or video
  permission, like Chrome, which reads your files only through the system picker), and ask about the test photo.
- **S1** in the Vault copy says "not needed here" instead of FAIL (the personal copy runs the shell's commands for the
  Vault), and whether the Vault blocks the shell; S2/S3 there say why they skip.
- **C2** says when the Vault blocks the shell, and what to do.
- **B3** explains how an app that is not allowed is caught (when it opens what it picked) and shows what each refused
  app tried.
- **R3** says SKIPPED instead of PASS while there is no folder grant to check yet; **R1** says how long after the boot
  it recorded.

## 0.1.0 — 2026-11-25

### Added
- **Diagnostics** (Phase 0, the proof build). One screen in each copy of the app: the personal copy (your normal
  apps) and the Vault copy (inside the work profile, badged icon in the Work tab). Every check says PASS, FAIL,
  SKIPPED (with the reason, e.g. "needs shell"), NEEDS YOU (look at something and answer) or NOT RUN, with the
  commands it ran and what it read back. **Copy report** copies everything, including the other copy's report when
  the two copies can talk.
- Shell through Shevery with the official Shizuku API: shows which way Shevery connected (its own client API or the
  Shizuku one), asks Shevery for permission, runs commands as the shell user.
- Creating the Vault: Android's own setup first; the shell way (Insular's manual setup) as a fallback, every command
  logged. Refused while any work profile already exists.
- Profile owner checks: a harmless policy on and off; cloning an app four ways; storage, media and All files access
  for a Vault app by policy, by the owner's app-ops (no shell) and by the shell's app-ops.
- The channel between the two copies (Insular's Shuttle idea) and two bridges that open a Vault test folder from the
  personal side through the system picker, with a lasting folder grant, an allowed list and an access log.
- Pause and resume the Vault (after you grant MODIFY_QUIET_MODE with adb), a reboot test, and Destroy the Vault after
  you type DESTROY VAULT.
