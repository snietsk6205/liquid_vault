# Session log

One entry per session, newest at the bottom: what was asked, what was done, known limits, questions, and the exact
next step.

## Session 1 — 2026-11-24 · Phase 0 (proof)

**Asked** (the full brief is `docs/BRIEF.md`): "Write docs/BRIEF.md and docs/PLAN.md, set up the project and CI, then do
Phase 0 only and stop at its gate." Load /liquid-android and /github-fast-ci and follow them; copy the kit and the CI
from liquid_launcher without modifying it; signing "with the liquid_launcher keystore (same secret names; tell me if any
are missing)".

**Read first**: Insular's source and docs (manual setup, profile-owner receiver, Shuttle, installer-session clone,
owner app-ops, File Shuttle = the picker's Work tab), the Shizuku client API 13.1.5 sources, Shevery's server and
Shevery-API constants (how its server finds clients and where it sends its binder), AOSP 15 sources (the profile
owner's app-op carve-out, `MODIFY_QUIET_MODE`'s protection level, public cross-profile APIs, default work-profile
intent filters since Android 13).

| # | Point | State | What |
|---|---|---|---|
| 1 | Skills loaded, house style | Done | Modules, kit, CHANGELOG/DECISIONS/session log, CI from the skills. |
| 2 | `docs/BRIEF.md`, `docs/PLAN.md` | Done | Brief verbatim; plan with the architecture, every Phase 0 check and the later phases. |
| 3 | Project setup | Done | `app`, `core/common` (21 JVM unit tests), `core/designsystem` (the kit from launcher 0.16.0). Builds locally (release + R8) and the tests pass. |
| 4 | CI | Done; emulator test runs | `build.yml` from the skill + a two-part emulator test on Android 14 (`ci/smoke.sh`: `vault` = Android's setup, channel, policies, bridges, pause, reboot, destroy; `shell` = official Shizuku + the app's shell path). Med approved the first held runs; results below ("Emulator runs"). |
| 5 | Signing | Done; **secrets missing** | The launcher has no signing secrets and its committed key is public (both repos are public). The workflow signs from four new secrets and lists the names it finds; without them it builds `…-test-key.apk` and refuses to publish (D4, Q1). |
| 6 | Phase 0 Diagnostics | Done | 36 checks across both copies, PASS/FAIL/SKIPPED/NEEDS YOU, evidence per check, Copy report (merged across the channel), typed confirmations. |
| 7 | Shell via Shevery | Done; emulator PASS with the official Shizuku server | Two doors (Shevery's own client API and the official Shizuku one); S1 reports which one Shevery used. Shevery itself: on the phone. |
| 8 | Create the Vault | Done; emulator PASS both ways | V1 Android's setup (offline, D18; finishes when the Vault appears, D22); V2 the shell way with every command logged; refusal while any work profile exists. |
| 9 | Owner policy, clone, storage | Done; emulator PASS (F1/F2/F4/F5 in run 10) | P1; C1–C4; F1–F8 including app-ops set by the profile owner without shell. |
| 10 | The bridge | Done; emulator PASS for the channel and both bridges' self-tests | Channel (L0/L1); bridge A (Work tab) and B ("Liquid Vault" root); access log; B3 refusal. The picker itself: on the phone. |
| 11 | Pause/resume, reboot, destroy | Done; emulator PASS | Q0–Q2, R1–R4 (a real reboot with the shell off), D1 (refused without the typed phrase, then PASS). |
| 12 | `TESTING.md` § Phase 0 | Done | 30 steps with fish/adb commands and taps. |
| 13 | Release 0.1.0 | **Not done** | Blocked by the signing secrets: CI found **none** of the four in this repository (Q1). |

**Emulator runs** (GitHub Actions, Android 14 `google_apis` x86_64; what each run found, and the fix):

| Run | Found | Fixed by |
|---|---|---|
| 4 | `dpm set-profile-owner --name` → "Unknown option"; Android's setup said "Can't set up device" (no role holder) | D19 (no `--name`), D18 (`ALLOW_OFFLINE`) |
| 5 | Channel intent found no activity; CrossProfileApps said no; F8's undo never reported; the launcher's "isn't responding" dialog hid the setup screens | D20 (filter directions), D21, F8 finishes at the next start, the test taps Wait |
| 7 | V1 made the Vault but never got Android's result, so it waited forever; no app to clone | D22; the test takes an app out of the Vault first |
| 8 | **Vault part all green.** Shell part: F7 read "allow" back as "no entry"; one V3 screen never started (CI race) | F6/F7 read Android's default mode; the test restarts a check whose screen did not start (D23) |
| 10 | **Both parts all green**; Android's setup now ends in the Vault copy, which connects the channel by itself. Found: Undo wrote the mode `default` instead of Android's default (`allow`); setting All files on an app that does not ask for it changes nothing | D24 |
| 11 | **Both parts all green**, no check restarted; F7's Undo reads back 6 of 6 (Android's defaults) | — |

Proven on stock Android 14, so a FAIL on the phone points at MagicOS: Android's setup (offline) and the shell way both
make the Vault; the official Shizuku client connects, asks permission and runs commands as uid 2000; the channel
connects both ways with no shell (forwarded intent) and survives a reboot; both bridges' providers serve the test
folder; the "block screenshots" policy; the profile owner's own app-ops (All files for the Vault copy, no shell);
`install-existing` by the shell (C2) and system-app enable (C4), while the owner's own `installExistingPackage` is
refused (C1, as Android documents); shell app-ops (F6); pause/resume; boot records on both sides after a real reboot
with the shell off; destroy through the channel; the typed confirmation refuses a wrong phrase; no crash.

**Known limits**
- F1, F2, F4 and F5 said SKIPPED on the emulator: no app in its image asks for storage or media access. F4/F5 use
  the owner app-op path that F8 proved; F1/F2 are documented profile-owner calls. The phone test covers all four.
- The shell's All files change did not stick for Camera, which does not ask for All files; on the phone, a file app
  that asks for All files shows whether F4–F7 can change it.
- The system picker's screens (bridge A's Work tab, bridge B's "Liquid Vault" root) cannot be driven in CI; the
  emulator test reads the same providers through self-tests. The picker flow is TESTING.md steps 19–23.
- Phase 0's allowed list is per copy and coarse (Liquid Vault + the system picker + chosen packages); Phase 2 replaces it.

**Questions for Med** (`docs/QUESTIONS.md`): Q1 the signing key (recommended: a new private key as four secrets),
Q2 keep the legacy Shizuku permission until S1 shows which door Shevery uses, Q3 prefer bridge B if it works, Q4 hide
the Vault copy's icon in Phase 1.

**Exact next step**: when Med has added the four signing secrets (Q1): publish 0.1.0 with a `[release]` commit (only
that commit carries the marker) or the workflow's "Publish a release" button, and give Med the release link. Then wait
for Med's Phase 0 report (TESTING.md § Phase 0); record each result in `DECISIONS.md` (which mechanisms work on
MagicOS) before starting Phase 1.

## Session 2 — 2026-11-25 · Phase 0 report, release 0.1.1, then Phase 1

**Asked**: "Here is my Phase 0 phone test report … go through it with me before you start Phase 1." For each
FAIL/SKIPPED/NOT RUN: test bug, expected Android behaviour or a real MagicOS block, with evidence, recorded in
DECISIONS; fix the test bugs and the C2/F6 cause "if it's what I think" in a small 0.1.1 with TESTING steps for only
the changed checks; stop on a real MagicOS block; otherwise start Phase 1 and stop at its gate. Med's checks to verify:
C2 = `DISALLOW_DEBUGGING_FEATURES` (check with `hasUserRestriction`, see whether clearing it fixes C2 and F6), F6 maybe
the same cause, F1/F4 a flawed test, S1 in the Vault "not applicable", and how rules by calling package refuse an app
when the picker is the caller.

Notes on the report: Med's answers to F2/F5/F7 and the reasons for B3/D1 arrived as the template's placeholders, so they
are treated as unanswered (none changes a conclusion: with Chrome, F2/F5/F7 would read "yes" whatever the policy). The
second copy of the Vault report is cut off; the first copy is complete.

| # | Point | State | What |
|---|---|---|---|
| 1 | Classify every result | Done | `DECISIONS.md` D25–D36, from the report, AOSP 15 sources (UserController, PermissionPolicyService, AppOpsService, ContentProviderHelper, UserRestrictionsUtils, UserTypeFactory, PackageInstallerSession) and Shizuku's server. |
| 2 | Med's C2 theory | Confirmed, with one open part | C2's error is AOSP's shell check for a user with "no debugging features"; stock Android does not set it on a new work profile. Whether the owner can lift it on MagicOS: P2 (new). |
| 3 | Med's F6 theory | Partly | F4 and F6's READ/WRITE/All files lines are Android keeping permission-backed app-ops in step (expected, also seen for the owner, who has no shell restriction); F6's READ_MEDIA lines are unexplained until 0.1.1's re-run (test op + P2). |
| 4 | F1/F4 "test flawed" | Confirmed for F1/F2 (Chrome), corrected for the details | F1/F2 already set the media permissions an app asks for; Chrome asks for none. F4 is expected Android behaviour (D28). |
| 5 | S1 in the Vault | Corrected | Not "Shevery serves only the personal side": the same shell check keeps Shevery out of the Vault (D27). Now INFO "not needed here". |
| 6 | Bridge caller = documentsui | Explained | The picker browses; the app is checked when it opens what it picked (D31). B3 now tells each refused app's story; TESTING uses Gmail. |
| 7 | CI | Fixed | Run 13 (main) failed: after a reboot right after a resume, the Vault copy was "Blocked by work policy". The test reboots first now (D35), and tests P2 end to end (D36). |
| 8 | Release 0.1.1 | See below | |

**Exact next step (0.1.1 part)**: Med runs `TESTING.md` § Phase 0 re-run and sends the report; if P2 says the owner
cannot lift "no debugging features", that is recorded as MagicOS behaviour and Q5 closes as "the shell stays out".

### Session 2, continued — 2026-11-26 · 0.1.1 report, then Phase 1 (release 0.2.0)

**Asked** (after a usage-limit pause): "continue from where you left off"; Med sent the 0.1.1 reports and wrote: "i
don't understand f6 and f7 in personal space, also storage for vault app, the instructions are ambiguous … using the
vault apps seems hard; in the future phases do you plan on making it better?"

| # | Point | State | What |
|---|---|---|---|
| 1 | 0.1.1 release | Done | Run 14: build, both emulator parts (P2 end to end: the owner blocks the shell, adb gets the phone's C2 error, the owner lets it back in) and the release passed. |
| 2 | 0.1.1 phone results | Recorded | D37–D41: "no debugging features" gone by itself; silent clone works; F1/F2 PASS with Aves; F4/F5 really passed (verdict fixed); F6/F7 retired; clearer test steps. |
| 3 | Med's questions | Answered | F6/F7 not needed; the storage section's results explained; Phase 1 replaces Diagnostics with real screens. |
| 4 | Phase 1 | Built | Home, Apps, the Vault's lock, VPN, Settings, What's new; VaultService + VaultActionActivity; waiting-actions queue; boot reminders; Vault copy icon hidden (Q4). 41 JVM unit tests. |
| 5 | Phase 1 emulator test | Passed (run 16) | Run 15: the Vault part passed; the shell part showed the shell may not `pm hide` (MANAGE_USERS). Personal Freeze now turns the app off (`pm disable-user`, D54); the frozen state is read from Android, so apps turned off in Settings show as Frozen too. Run 16: both parts passed (the shell turns Camera off and on, Android's record says so, the Apps list shows Frozen and back; the owner's freeze, suspend, lock, VPN and icon in the Vault; reboot, pause/resume, destroy). 43 JVM unit tests. A call to the Vault copy that its screen no longer waits for now ends quietly instead of logging "could not list the Vault's apps". |
| 6 | Release 0.2.0 | Release commit | CI runs both emulator parts again and publishes only if they pass. |

**Known limits**
- Not tested on stock Android in CI: the installer-session copy and Android's uninstall question (they need taps on
  Android's dialogs), the Vault's own lock (it needs a PIN typed into Android's screen), VPN with a real VPN app.
  These are in TESTING § Phase 1.
- A personal app Android protects, or one another system app turned off, cannot be frozen or unfrozen by the shell; the
  shell's reason is shown.
- B3 (an app refused by the bridge) is still not run on the phone; it belongs to Phase 2.

**Questions for Med**: Q5 (let the shell into the Vault: moot while the phone does not set "no debugging features"),
Q6 (what "hide" means).

**Exact next step**: Med tests 0.2.0 (`TESTING.md` § Phase 1) and sends the report. Then Phase 2 (access rules).

### Session 3 — 2026-11-27 · Phase 1 report, then Phase 2 (release 0.3.0)

**Asked**: Med sent the 0.2.0 phone report (both copies): "all of them worked except for 12 … it showed an error"
(screenshot: "Not done: could not start the copy: NameNotFoundException: Package com.chethan616.clearpdf not found for
user 0"), and "continue". Med had merged the branch into main (PR #3) after 0.2.0.

| # | Point | State | What |
|---|---|---|---|
| 1 | Phase 1 gate | Passed | Every step but 12 (D61). |
| 2 | Step 12 | Fixed | The Vault copy cannot look up an app that is only on the personal side (AOSP: system apps only; LauncherApps refuses profiles). The personal copy now names the APK files (D55). Emulator: a downloaded test app copied without the shell, Install tapped, installed (run 20). |
| 3 | Reports | Better | The debug log survives restarts and marks errors "!" (D56): the 0.2.0 report had lost step 12's error. |
| 4 | CI | Note | Run 19 was held by GitHub ("action required", no jobs) when a push changed the workflow file; the workflow stays as on main and the test app is built with the SDK's tools instead (D60). The force push to restart the branch from main was refused by the session's safety check, so work continues on top of the merged history (a pull request still shows only the new commits). |
| 5 | Phase 2 | Built | Rules (own files; the other side's files: none / folders / all, read-only or read-write; presets), the bridge both ways, access log, backup and restore (D57–D60). Locked folder moved to Phase 3 (D62). |
| 6 | Phase 2 emulator test | Passed (run 23) | A test app with code lists, reads and writes through lent folders both ways, refused without a rule, outside its folders and when read-only; both logs; own files for a Vault app (owner: All files and the photo permission) and a personal app (shell); the two new screens open. Run 21 had found two things: the test passed values with spaces unquoted (fixed in the test), and Android gives All files only to apps that ask for it (Liquid Vault now sets it only for those and says so, D57). |
| 7 | Release 0.3.0 | Release commit | One release this session. |

**Known limits**
- On the personal side, Liquid Vault needs "All files access" once (Android's setting or the shell) before Vault apps can
  reach personal files.
- The picker shows what at least one app of its side may reach (Android does not say which app opened it); the app is
  checked when it opens what was picked. The Vault's test folder stays visible in the personal picker for B2/B3.
- Saving through the picker (ACTION_CREATE_DOCUMENT) creates the empty file before the app writes into it; if the app
  may not write there, an empty file can stay.

**Questions for Med**: Q6 (what "hide" means) is still open; Q5 stays moot while the Vault has no "no debugging
features".

**Exact next step**: Med tests 0.3.0 (`TESTING.md` § Phase 2) and sends the report. Then Phase 3 (file manager).

### Session 4 — 2026-12-04 · Phase 2 report, then Phase 3 (release 0.4.0)

**Asked**: Med sent the 0.3.0 report (both copies, a week of use) and wrote: "is everything good, if so ask me
questions then continue". Answers: Phase 2 steps "if I remember correctly they all worked"; file manager "what you
recommend" (lean, own code); Locked folder behind fingerprint or PIN; hide = Freeze.

| # | Point | State | What |
|---|---|---|---|
| 1 | Phase 2 gate | Passed | D63: real use in the report (Material Files in the Vault reading personal files, Liquid Launcher reading a Vault folder); no refusal on the phone, checked on the emulator. |
| 2 | Report | Better | Allowed bridge calls no longer fill the debug log; the access log is summed up per app (D67). |
| 3 | Questions | Closed | Q6 (D66); file manager approach (D64); Locked folder lock (D65). |
| 4 | Phase 3 | Built | Files (Personal, Vault, Locked, Raw), transfers with progress and Cancel, the Locked folder and its access rule, open with and share (D64–D71). 67 JVM unit tests. |
| 5 | Phase 3 emulator test | Passed (run 25) | Folder copy into the Vault, no overwrite, move into the Locked folder, an app refused and then allowed the Locked folder by its rule, a shared file, raw Android/data listed and copied out by the shell. The release run checks again, with the Personal tab fix (it always showed the All files card) and a check that Files lists your folders. |
| 6 | Release 0.4.0 | Release commit | One release this session. |
| 7 | GitHub tools | Note | The GitHub MCP tools were retired for this session; CI is read with `gh api`. |

**Known limits**
- Biometric unlocking cannot be tested on the emulator (no fingerprint, no lock screen there); the Locked folder's
  files and its bridge rule are.
- Raw paths need Shevery, and Liquid Vault's All files access on the personal side (the staging folder).
- No archives or network shares in Files: the Material Files app does those, through the bridge.

**Exact next step**: Med tests 0.4.0 (`TESTING.md` § Phase 3) and sends the report. Then Phase 4 (design).

### Session 4, continued — 2026-12-04 · Phase 3 report, then Phase 4 (release 0.5.0)

**Asked**: "ok i tested and everything seems fine, read the report and if everything is fine continue and tell me
in what phase are we, are we almost complete, are we good to go to phase 4 the design". Answers to the design
questions: background **wallpaper colours** (picture and plain in Settings with a live preview), **a colour per
side**, **thumb-first Home**.

| # | Point | State | What |
|---|---|---|---|
| 1 | Phase 3 gate | Passed | D81. Four of six phases done (0–3); Phase 4 built; Phase 5 (launcher integration) is last. |
| 2 | Settings | Built | One registry (D72): five pages, search with typo forgiveness, changed dots, Reset, Recently changed, Reset every setting (typed RESET), one-file backup (typed REPLACE, D76). The 0.2.0 boot options keep their keys. |
| 3 | Look | Built | The app's own background (D73), glass on Home's bar, the settings search and the Files bar (D74), a colour per side and Light or dark (D75), live preview on the Look page. |
| 4 | Motion and Home | Built | Feel, Speed, Haptics drive the kit (D78); thumb-first Home (D77); squishy buttons, staggered rows, tiles flying into headings. |
| 5 | Files | Built | Hidden files, order, when the Locked folder locks; selection actions in a glass bar (D79). |
| 6 | Smoothness | Built | Frame meter lines in Diagnostics and the report (D80); the emulator test checks still screens draw nothing and takes screenshots of each new screen. |
| 7 | Tests | 75 JVM unit tests | Settings registry, search, export/import, backup format, file order. Emulator runs 27 and 28 passed every Phase 4 check (a still Home and Motion page draw no frames). |
| 8 | Before release | Fixed | The emulator's screenshots showed "Wallpaper colours" filling its segment (Med's phone is narrower) and the glass bar vanishing on the plain background: choice buttons now widen to their labels and tinted glass has an edge (D82). The test also draws Settings at Med's width (360 dp). |
| 9 | Release 0.5.0 | Released | The second release of this session: https://github.com/snietsk6205/liquid_vault/releases/tag/v0.5.0 |

**Known limits**
- The Vault copy keeps its own settings: its few screens (rarely opened) use the default look.
- Glass bends Liquid Vault's own background, not the cards scrolling under a floating bar (a floating bar hides what
  is under it); smoothness is judged on the phone only (the emulator draws in software).
- The ticks follow Android's own touch-vibration setting: off there, no tick here.

**Exact next step**: Med tests 0.5.0 (`TESTING.md` § Phase 4) and sends the report. Then Phase 5 (launcher
integration), which needs changes in the launcher's repository: Med allows them in a session, or makes them himself.


### Session 4, continued — 2026-12-04 · 0.5.0 report and design review, then the pills (release 0.6.0)

**Asked**: Med's review of 0.5.0, with screenshots: "in the picture that has liquid vault at the top: i want that
area to be replaced with something nice and consistent like a small top pill [reason is that it takes too much space
and not good looking] the bottom pill is supposed to be floating and nicer looking, and i want to be able to change
the placement the buttons"; "the files is not good, all of that at the top is wasted space … the personal vault
locked and raw should be at the bottom … [you don't have to type them just give them logos] so they should be linked,
also the popup when i hold should be better and around the area i clicked not at the bottom"; "i don't want you to
change anything in the code until we agree on a nicer design". After the mockup: "ok good, continue, do what you
recommend, i agree on the design you gave me, i'll merge after you release this version."

| # | Point | State | What |
|---|---|---|---|
| 1 | 0.5.0 on the phone | Passed | D89: no crash, nothing new failing; 2.4 % of 22 042 frames late; about 15 ms of GPU work a frame on every screen. |
| 2 | Design | Agreed | A clickable mockup at Med's width (https://claude.ai/artifact/D6kbTqvVfPVXve6jFhShVY), then Med's four answers, all as recommended: Settings keep their headings; tapping a file opens it; the places as icons with the current one named; the same pills on Apps. |
| 3 | Pills | Built | D83: one top pill and one bottom pill drawn over the pages, each screen handing over what they show; lists fade under them (strip masks, no live blur). |
| 4 | Home | Built | D84: the status pill (running or paused, lock, shell, optionally the number of apps) and the gear; the bottom pill holds 2–5 buttons you choose, named or not, wide, left or right; hold it to rearrange; Settings › Pills. Whatever is not in the pill stays on Home. |
| 5 | Files | Built | D85, D86: the top pill (Back, where you are with a menu of the folders above, count and free space, ⋯), the places in the bottom pill, + (New folder, Import files), tap opens, the menu where you hold with the row lifted, selection in the pills, pull to refresh. |
| 6 | Apps and Access rules | Built | D87: search at the top, the two sides at the bottom with their numbers; the rule editor keeps its heading. |
| 7 | Resume glitch | Fixed | D88: calls to the Vault copy wait up to 8 s for its channel right after Resume. |
| 8 | Smoothness | Next report | The frame lines now name the glass and the background (D89); `TESTING.md` step 23 compares them. The cause of the 15 ms is not found yet. |
| 9 | Tests | 76 JVM unit tests; emulator | The emulator test now checks Home's pills (top pill options, rearranging, adding a button), Files (the menu where you hold, selecting, the Locked place), Apps' pills, Settings › Pills, and Home and Files at Med's width (360 dp). Run 47366962570 passed every check but one, which expected "Lock now" where the emulator's Vault (no lock of its own) rightly says "Lock"; the check is fixed, and a wait for a Settings row that "Recently changed" pushes off screen (20 s lost) now waits for what the check reads. Its screenshots showed the − of a button too far from its icon (moved onto the icon's edge) and the width option titled like its section (now "Wide, left or right"). The first release run (47369954041) then stopped before publishing: a "Liquid Vault isn't responding" dialog covered Android's Install screen in the Vault and the three screens after it, on an emulator so starved that its own system UI stopped responding a few minutes later; the trace was lost with the reboot. The test now dismisses such a dialog wherever it waits for a screen and keeps Android's ANR trace (why, and each main thread), as the CI notes say. |
| 10 | Release 0.6.0 | Released | The third release of this session, which Med asked for: build 32 (run 47373388712, every check of both emulator parts passed, no "not responding" dialog), https://github.com/snietsk6205/liquid_vault/releases/tag/v0.6.0 |

**Known limits**
- The bottom pill sits wide, left or right; it cannot be dragged anywhere on the screen (it would cover the content;
  order and side give the same comfort).
- The pills bend Liquid Vault's own background, not the rows under them: the rows fade out instead (a live blur of
  the list would cost GPU time on every scrolled frame).
- The Vault copy's few screens (rarely opened) keep the old look.
- Smoothness is judged on the phone only (the emulator draws in software).

**Exact next step**: Med tests 0.6.0 (`TESTING.md` § 0.6.0), sends the report, and merges this branch into main
(a pull request from `ccr-fb1692aa-5r879i`, "Create a merge commit"). Then the launcher's problems in their own
session, and last Phase 5 (launcher integration), in a session with both repositories and Med's permission to change
the launcher.

## Session 5 — 2026-12-25 · 0.6.0 report, Phase 5's Vault half, and 0.7.0

**Asked**: "Learn my taste from liquid launcher (liquid) and complete tge project. Add some wow features.", with the
report of 0.6.0 from both copies.

**Read from the report**: no crash and nothing new failing. Apps were refused without Med hearing of it; the same files
were copied to the Vault twice; many apps were copied one by one; the GPU took 9.8 to 16.4 ms a frame against 11.1; and
the report itself carried private file names.

**Done**: the launcher's door (D90), refused apps as questions (D91), twin folders (D92), Send to the Vault (D93),
reports without file names (D94), tile and shortcuts (D95), the wave (D96), the cheaper glass (D97), several apps at once
(D98), `ci/cloud-setup.sh`, `sky/map.json`.

**Level reached**: unit tests for the rules (`SevenTest`); emulator checks were added to `ci/smoke.sh` for asks, twins,
sending, the door and reports (all 278 checks of run 51697563201 passed). Not tested by any machine: the
notification's buttons, the tile, the shortcuts, selecting several apps, and how the wave looks and feels.

**Known limits**
- The launcher does not use the door yet; its repository was only read.
- That the door is shut to the launcher's old public key is Android's rule, not something we tested.
- Whether the cheaper glass helps is unknown until the next report.
- The Sky Atlas vault and `sky-sync` are on Med's PC, which was not connected: no session note was written there.

**Then Med said**: "yes release 0.7.0 and add the launcher half too." So 0.7.0 is released from this branch, and the
launcher's half is built in its own repository, on its own branch.

0.7.0 is build 36 (run 51762817331, every check passed), https://github.com/snietsk6205/liquid_vault/releases/tag/v0.7.0

**Exact next step**: Med tests 0.7.0 (`TESTING.md` § 0.7.0) and sends the report. The launcher's half (Pause, Resume and
Lock on its home screen) is on the launcher's branch, for its 0.21.0.
