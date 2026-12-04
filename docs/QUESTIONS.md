# Questions for Med

Two open questions (Q5, Q6); work goes on with their defaults meanwhile. Answered ones stay here with Med's answer; the design
follows the answer.

| # | Question | Answer |
|---|---|---|
| Q1 | **Signing key.** You asked for the launcher's keystore with "the same secret names", but the launcher has **no signing secrets**: its keystore and passwords are committed in `liquid_launcher` (launcher D19: "must be rotated if the repo ever becomes public"), and **both repos are public now**, so anyone can download that key. For the Vault (a profile owner, later a signature-permission API for the launcher) a public key means anyone could sign an app that passes the Vault's signature checks or installs as an update. Options: **(A, recommended)** a new private key, made on your PC, stored only as the four secrets in `liquid_vault`; in Phase 5 the launcher moves to the same key with Android's key rotation (it updates in place and keeps its data). **(B)** the launcher's current key, as secrets (works with today's launcher at once, but it is public). Commands for both are below. | **A.** Med made a new private key and added the four secrets to `liquid_vault`. In Phase 5 the launcher moves to this key with Android's key rotation. |
| Q2 | **Legacy Shizuku permission.** Besides Shevery's own client permission, the official Shizuku library asks for `moe.shizuku.manager.permission.API_V23` (requested, never defined). Keep it until check S1 shows which door Shevery uses, then drop the unused one? | Yes (the default): keep both for Phase 0; drop the door Shevery does not use after the phone's S1 result. **Update 2026-11-25 (D32):** Shevery used its own door; the official one stays anyway, because the emulator test can only run the official Shizuku server, which uses it. |
| Q3 | **Bridge A's side effect.** Opening the picker's Work tab to personal apps may also show the Vault's own folders (Internal storage, Images…) to any personal app you pick with; Diagnostics asks what you saw. If bridge B works on your phone, should Phase 2 use only B and keep the Work tab closed? | Yes (the default): prefer B; A only if B fails on MagicOS. |
| Q4 | **The Vault copy's icon** in the Work tab of your launcher: needed in Phase 0 (its Diagnostics). Hide it in Phase 1 (opened from the personal copy instead)? | Yes (the default): hide it in Phase 1, with an option to show it. |
| Q5 | **Let the shell into the Vault?** (open; matters only if P2 shows the owner can lift "no debugging features", D26) On your phone the Vault keeps the shell out. With the shell let in, cloning is silent (`pm install-existing`, no "install?" question) and the shell can change Vault apps' app-ops, but adb, Shevery and every app you allow in Shevery can also act inside the Vault (list, install and remove its apps, start them, read its shared storage; never other apps' private data). **(A, recommended)** keep it closed by default; Phase 1 clones with the installer session (one Android "install?" per app) and switches built-in apps on with no copy; a switch **Let the shell into the Vault** in the Shell card opens it while you want it and closes it again when off. **(B)** open it when the Vault is set up, for silent cloning whenever Shevery runs. | — (default A meanwhile) |
| Q6 | **"Hide" apps** (closed). The brief says "clone, freeze, hide and pause apps". Android has two states Liquid Vault can set: **frozen** (gone from launchers, cannot run, data kept: hidden in the Vault, turned off on the personal side, D54) and **suspended** (icon stays grey, cannot open). Phase 1 offers Freeze and Suspend on both sides, and reads "hide" as Freeze. **(A, recommended)** keep it that way. **(B)** "hide" means something else for you (for example: only the icon disappears while the app keeps running, like a VPN or sync app): say which apps, and I will look for a way (Android gives the owner no "icon only" switch for other apps; the shell can turn off an app's launcher entry). | **Closed 2026-12-04**: hide = Freeze (Med, D66). |

## Q1: the commands (fish shell, on your Linux PC) — done with option A

You need `keytool` (comes with any JDK: `sudo apt install openjdk-21-jdk-headless` or your distribution's package)
and `gh` logged in (`gh auth login`). Keep the `.jks` file and its passwords somewhere safe (a password manager and a
backup): losing it means no more updates without reinstalling.

**Option A — a new private key (recommended):**

```fish
keytool -genkeypair -v -keystore ~/liquid-release.jks -alias liquid -keyalg RSA -keysize 4096 -validity 36500 -dname "CN=Liquid apps"
```

It asks for a password twice (the store password; use the same one when it asks for the key password, or press Enter
if it offers to reuse it). Then:

```fish
base64 -w0 ~/liquid-release.jks | gh secret set SIGNING_KEYSTORE_BASE64 -R snietsk6205/liquid_vault
```

```fish
gh secret set SIGNING_STORE_PASSWORD -R snietsk6205/liquid_vault
```

```fish
gh secret set SIGNING_KEY_PASSWORD -R snietsk6205/liquid_vault
```

```fish
gh secret set SIGNING_KEY_ALIAS -R snietsk6205/liquid_vault --body liquid
```

(`gh secret set` without `--body` asks you to paste the value, so passwords never land in your shell history.)

**Option B — the launcher's current key** (from your clone of `liquid_launcher`):

```fish
base64 -w0 keystore/liquid-launcher.jks | gh secret set SIGNING_KEYSTORE_BASE64 -R snietsk6205/liquid_vault
```

```fish
gh secret set SIGNING_STORE_PASSWORD -R snietsk6205/liquid_vault --body liquid-launcher
```

```fish
gh secret set SIGNING_KEY_PASSWORD -R snietsk6205/liquid_vault --body liquid-launcher
```

```fish
gh secret set SIGNING_KEY_ALIAS -R snietsk6205/liquid_vault --body liquid
```

Either way, the next CI run prints "Signing: with the release key from the secrets" (and the names, never the values,
of the secrets it found). Then the release can be published: say so, or start it yourself with **Actions › Build › Run
workflow**, branch `claude/liquid-vault-android-gxlze8`, "Publish a release" ticked.

