#!/usr/bin/env bash
# Exercise the real apksigner against synthetic originals. No device or private keys.
set -euo pipefail
umask 077
script="$(cd "$(dirname "$0")" && pwd)/homefield_update.sh"
sdk="${ANDROID_HOME:?Set ANDROID_HOME}/platforms/android-35/android.jar"
[[ $# == 2 ]] || { echo "Supply unsigned TV and phone APK paths in that order"; exit 1; }
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
export HOME="$work"
for key in valid wrong; do
    keytool -genkeypair -alias test -keyalg RSA -dname "CN=Disposable $key" -storepass testonly -keystore "$HOME/$key.p12" -validity 2
done
reject() {
    local expected=$1
    shift
    if bash "$script" "$@" <<<testonly > "$HOME/result" 2>&1; then
        echo "Expected failure for $expected"; exit 1
    fi
    grep -F "$expected" "$HOME/result" || { cat "$HOME/result"; exit 1; }
}
for target in tv phone; do
    if [[ $target == tv ]]; then app=com.gathin.homefieldtv; apk=$1; other=$2
    else app=com.gathin.tvhomephone; apk=$2; other=$1; fi
    ref="$HOME/$app.apk"
    echo "<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"$app\" android:versionCode=\"1\"><uses-sdk android:minSdkVersion=\"26\"/><application android:hasCode=\"false\"/></manifest>" > "$HOME/AndroidManifest.xml"
    aapt package -f -M "$HOME/AndroidManifest.xml" -I "$sdk" -F "$HOME/stub.apk"
    apksigner sign --ks "$HOME/valid.p12" --ks-pass pass:testonly --out "$ref" "$HOME/stub.apk"
    bash "$script" "$target" "$ref" | grep -F 'Installed version code 1'
    digest=$(sha256sum "$apk")
    args=("$target" "$ref" "$apk" "${digest%% *}")
    bash "$script" "${args[@]}"
    reject 'checksum mismatch' "$target" "$ref" "$apk" "$(printf '%064d' 0)"
    reject 'wrong app ID' "$target" "$ref" "$other" "$(sha256sum "$other" | cut -d' ' -f1)"
    reject 'version must exceed' "$target" "$ref" "$ref" "$(sha256sum "$ref" | cut -d' ' -f1)"
    reject 'Signer mismatch' "${args[@]}" "$HOME/wrong.p12" test
    bash "$script" "${args[@]}" "$HOME/valid.p12" test <<<testonly
    reject 'Output already exists' "${args[@]}" "$HOME/valid.p12" test
done
