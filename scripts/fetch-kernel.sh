#!/usr/bin/env bash
set -euo pipefail

TAG="gypsophila-android-v0.1-20261228-0559"
AAR="app/libs/geckoview-release.aar"
URL="https://github.com/luogen-vip/runner-specs/releases/download/${TAG}/geckoview-release.aar"
SHA="611b62b2bd32170c83d22c06d79fff48e32756171ec7437257d866af484e1e62"

mkdir -p app/libs
echo "Downloading ${TAG} ..."
curl -L --fail --retry 3 -o "$AAR" "$URL"

echo "${SHA}  ${AAR}" | sha256sum -c -

# The upstream AAR declares minCompileSdk=37; this project builds with 35.
# Only patch the metadata entry, leave classes.jar and JNI .so untouched.
TMP="$(mktemp -d)"
mkdir -p "$TMP/META-INF/com/android/build/gradle"
cat > "$TMP/META-INF/com/android/build/gradle/aar-metadata.properties" <<'EOF'
aarFormatVersion=1.0
aarMetadataVersion=1.0
minCompileSdk=35
minCompileMinorSdk=0
minCompileSdkExtension=0
minAndroidGradlePluginVersion=1.0.0
coreLibraryDesugaringEnabled=false
EOF
(cd "$TMP" && zip -q "$OLDPWD/$AAR" META-INF/com/android/build/gradle/aar-metadata.properties)
rm -rf "$TMP"
echo "Kernel ready: $(du -h "$AAR" | cut -f1)"
