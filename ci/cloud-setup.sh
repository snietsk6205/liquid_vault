#!/usr/bin/env bash
# Prepares a cloud session (or any Linux machine with Java 21) to build Liquid Vault: the Android SDK, and Google's
# mirror of Maven Central, which refused cloud machines more than once (429). About a minute; safe to run again.
# Used by hand, never by CI. From Liquid Launcher.
set -euo pipefail
repo="$(cd "$(dirname "$0")/.." && pwd)"
sdk="${ANDROID_HOME:-$HOME/android-sdk}"
api="$(sed -n 's/^compileSdk = "\(.*\)"/\1/p' "$repo/gradle/libs.versions.toml")"

if [ ! -x "$sdk/cmdline-tools/latest/bin/sdkmanager" ]; then
  tmp="$(mktemp -d)"
  curl -sSfL -o "$tmp/tools.zip" https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$sdk/cmdline-tools"
  mv "$tmp/cmdline-tools" "$sdk/cmdline-tools/latest"
  rm -r "$tmp"
fi
# `yes` ends with a broken pipe when sdkmanager has read enough, which is not a failure.
(yes || true) | "$sdk/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$sdk" --licenses >/dev/null
"$sdk/cmdline-tools/latest/bin/sdkmanager" --sdk_root="$sdk" "platforms;android-$api.0" "build-tools;$api.0.0" "platform-tools" >/dev/null

# local.properties is not committed.
echo "sdk.dir=$sdk" > "$repo/local.properties"

mkdir -p "$HOME/.gradle/init.d"
cat > "$HOME/.gradle/init.d/maven-central-mirror.init.gradle.kts" <<'KTS'
// Written by liquid_vault/ci/cloud-setup.sh.
val mirror = "https://maven-central.storage-download.googleapis.com/maven2/"
settingsEvaluated {
    pluginManagement.repositories.clear()
    pluginManagement.repositories { google(); maven { url = uri(mirror) }; gradlePluginPortal() }
    dependencyResolutionManagement.repositories.clear()
    dependencyResolutionManagement.repositories { google(); maven { url = uri(mirror) } }
}
allprojects {
    tasks.withType<Test>().configureEach { systemProperty("robolectric.dependency.repo.url", mirror.trimEnd('/')) }
}
KTS
echo "Ready: Android $api in $sdk. Now: ./gradlew testDebugUnitTest :app:assembleRelease"
