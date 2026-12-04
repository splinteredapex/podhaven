#!/usr/bin/env bash
# Builds a signed release APK on Linux. Needs Java 17+ and access to dl.google.com.
set -euo pipefail
cd "$(dirname "$0")"

SDK="${ANDROID_HOME:-$HOME/android-sdk}"
if [ ! -x "$SDK/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo "Installing Android command-line tools into $SDK"
  mkdir -p "$SDK/cmdline-tools"
  curl -fsSL -o /tmp/cmdtools.zip https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
  unzip -q -o /tmp/cmdtools.zip -d "$SDK/cmdline-tools"
  rm -rf "$SDK/cmdline-tools/latest"; mv "$SDK/cmdline-tools/cmdline-tools" "$SDK/cmdline-tools/latest"
fi
export ANDROID_HOME="$SDK"
yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null || true
"$SDK/cmdline-tools/latest/bin/sdkmanager" "platforms;android-35" "build-tools;35.0.0" "platform-tools" >/dev/null
echo "sdk.dir=$SDK" > local.properties

# Self-signed release key (kept out of git). Back up podhaven.jks: updates must be signed with the same key.
if [ ! -f keystore.properties ]; then
  PASS=$(head -c 24 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 20)
  keytool -genkeypair -v -keystore podhaven.jks -alias podhaven -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$PASS" -keypass "$PASS" -dname "CN=Podhaven, O=Personal" >/dev/null 2>&1
  printf 'storeFile=podhaven.jks\nstorePassword=%s\nkeyAlias=podhaven\nkeyPassword=%s\n' "$PASS" "$PASS" > keystore.properties
fi

GRADLE=./gradlew
command -v gradle >/dev/null && GRADLE=gradle
$GRADLE --no-daemon assembleRelease
cp app/build/outputs/apk/release/app-release.apk ./Podhaven.apk
echo "Built: $(pwd)/Podhaven.apk"
