# The launcher's door

How Liquid Launcher (or any app signed with Liquid Vault's own key) sees and controls the Vault. It is Phase 5's Vault
half, in Liquid Vault since 0.7.0 (`door/LauncherDoor.kt`, D90). The launcher's half is `VaultDoor.kt` in its repository
(its D240), for its 0.21.0.

## Who may use it

The permission `dev.liquid.vault.permission.CONTROL` has the level **signature**: Android gives it only to apps signed
with the key Liquid Vault is signed with. The launcher has that key since its 0.18.0. An app signed with the launcher's
old, public key must not get it; that is still to be checked on the phone (`TESTING.md` § 0.7.0).

In the launcher's manifest:

```xml
<uses-permission android:name="dev.liquid.vault.permission.CONTROL" />
<queries><provider android:authorities="dev.liquid.vault.launcher" /></queries>
```

If the launcher was installed before Liquid Vault, Android gives it the permission at its next update.

## How to call

```kotlin
val answer = context.contentResolver.call(Uri.parse("content://dev.liquid.vault.launcher"), "state", null, null)
```

Call it off the main thread: `pause` and `resume` answer when Android is done, which takes seconds.

| Call | Answer | What it does |
|---|---|---|
| `state` | `ok`, `vault`, `paused`, `canPause`, `channel` | Nothing; quick, it never waits for the Vault copy. `paused` is missing when there is no Vault. |
| `pause` | `ok`, `message`, `paused` | Pauses the Vault: its apps stop and its files are locked away. |
| `resume` | `ok`, `message`, `paused` | Resumes it; Android may ask for the Vault's own lock. |
| `lock` | `ok`, `message`, `paused` | Locks the Vault (with a lock of its own; else as Liquid Vault's Lock does). |

Every answer also has `api` (now 1). It grows only when an answer changes its meaning; new calls and keys do not change
it. An unknown call answers `ok = false` with a message. `message` is a plain sentence that can be shown as it is.
Without the permission, Android throws a `SecurityException`.

## What it cannot do

It does not open files, change access rules or destroy the Vault. The launcher gets files as every app does: an access
rule in Liquid Vault, then the "Liquid Vault" place in Android's file picker (for example for a wallpaper). Vault apps in
the launcher's drawer need nothing from here (`LauncherApps`).
