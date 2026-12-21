#!/usr/bin/env bash
# Private signing on the owner's computer or Termux. Never installs or uninstalls.
set -euo pipefail
umask 077
export LC_ALL=C
die() { printf '%s\n' "$*" >&2; exit 1; }
[[ $# == 2 || $# == 4 || $# == 6 ]] || die "Usage: bash homefield_update.sh tv|phone installed.apk|adb:SERIAL [unsigned.apk SHA256 [keystore alias]]"
case "$1" in
    tv) app=com.gathin.homefieldtv ;;
    phone) app=com.gathin.tvhomephone ;;
    *) die "Expected tv or phone" ;;
esac
for tool in aapt apksigner sha256sum mktemp awk sed; do
    command -v "$tool" >/dev/null || die "Missing $tool"
done
base="$HOME/.homefield-updates"
mkdir -p "$base"
work=$(mktemp -d "$base/check.XXXXXXXX")
trap 'rm -rf -- "$work"' EXIT
reference=$2
case "$reference" in
    adb:*)
        serial=${reference#adb:}
        [[ -n "$serial" ]] || die "Missing paired device serial"
        remote=$(adb -s "$serial" shell pm path "$app" | tr -d '\r' | sed -n 's/^package:\(.*\/base\.apk\)$/\1/p')
        [[ "$remote" == /data/app/*/base.apk && "$remote" != *$'\n'* ]] || die "No unique installed base APK"
        reference="$work/installed.apk"
        adb -s "$serial" pull "$remote" "$reference" >/dev/null
        ;;
esac
identity() {
    local info version
    info=$(aapt dump badging "$1") || return 1
    [[ "$info" == "package: name='$app' versionCode='"* ]] || return 1
    version=$(printf '%s\n' "$info" | sed -n "1s/.*versionCode='\\([0-9]*\\)'.*/\\1/p")
    [[ "$version" =~ ^[1-9][0-9]{0,9}$ ]] || return 1
    printf '%s' "$version"
}
fingerprint() {
    local report cert
    report=$(apksigner verify --print-certs "$1") || return 1
    cert=$(printf '%s\n' "$report" | awk '/^Signer #[0-9]+ certificate SHA-256 digest:/{ print tolower($NF) }')
    [[ "$cert" =~ ^[0-9a-f]{64}$ ]] || return 1
    printf '%s' "$cert"
}
old=$(identity "$reference") || die "Original app identity could not be verified"
expected=$(fingerprint "$reference") || die "Cannot verify a single original signer"
if [[ $# == 2 ]]; then
    printf 'App %s\nInstalled version code %s\nSigner SHA-256 %s\n' "$app" "$old" "$expected"
    exit 0
fi
[[ "$4" =~ ^[0-9a-f]{64}$ ]] || die "Expected a SHA-256 digest"
cp -- "$3" "$work/input.apk"
actual=$(sha256sum "$work/input.apk")
[[ "${actual%% *}" == "$4" ]] || die "Build checksum mismatch"
new=$(identity "$work/input.apk") || die "Update has the wrong app ID"
(( new > old && new <= 2100000000 )) || die "Update version must exceed $old"
printf '%s %s -> %s\nOriginal signer SHA-256 %s\n' "$app" "$old" "$new" "$expected"
if [[ $# == 4 ]]; then
    echo 'Preflight only. Signing compatibility has not been confirmed.'
    exit 0
fi
[[ -f "$5" && -n "$6" ]] || die "Original signing key and alias required"
out="$base/$app-$new.apk"
[[ ! -e "$out" ]] || die "Output already exists"
apksigner sign --ks "$5" --ks-key-alias "$6" --out "$work/signed.apk" "$work/input.apk"
got=$(fingerprint "$work/signed.apk") || die "Signature verification failed"
[[ "$got" == "$expected" ]] || die "Signer mismatch. Keeping the installed app untouched."
[[ "$(identity "$work/signed.apk")" == "$new" ]] || die "Signed package identity changed"
ln "$work/signed.apk" "$out"
sha256sum "$out"
echo 'Signature and version verified. Nothing installed.'
