# Homefield update checks

For in-place updates of the original Android apps, use the original package IDs and matching signing keys. The parallel Matchday TV key and the preview builds are separate. The commands below do not install apps, change the launcher, upload APKs or create keys.

## Check an existing installation

The two-argument check needs no update APK, keystore or password. With an existing authorized ADB connection, substitute the exact device identifier from adb devices. A local copy of the original signed APK also works in place of adb:SERIAL.

```sh
bash tools/homefield_update.sh tv adb:TV_SERIAL
bash tools/homefield_update.sh phone adb:PHONE_SERIAL
```

The report contains the package ID, version code and public certificate fingerprint. The temporary APK copy is removed at exit. Never share a keystore or password.

## Build

Run from the repository root with Gradle 8.9, JDK 17 and the Android SDK. The candidate codes below must exceed the installed codes. The init script disables automatic debug signing for this invocation only.

```sh
gradle -p tvapp -I "$PWD/tools/homefield_release.gradle" -PhomefieldUpdateCode=138 :app:assembleRelease
gradle -p phone/tvhome-phone -I "$PWD/tools/homefield_release.gradle" -PhomefieldUpdateCode=241 :app:assembleRelease
sha256sum {tvapp,phone/tvhome-phone}/app/build/outputs/apk/release/app-release-unsigned.apk
```

Record the unsigned hashes on the build machine. Keep the TV and phone files in separate directories. Use the trusted build hashes when checking the copies.

## Verify privately

Use Bash, aapt, apksigner and sha256sum on the machine holding the original signing keys. Use either a trusted copy of the currently installed base APK or an already paired device under your control. Replace installed.apk with adb:SERIAL to read the base APK over an existing ADB connection. This requires adb. The device stays unchanged.

```sh
bash tools/homefield_update.sh tv installed.apk unsigned.apk "$TV_SHA256"
bash tools/homefield_update.sh phone installed.apk unsigned.apk "$PHONE_SHA256"
```

These commands check the original certificate, package name, version increase and build hash. They do not establish that a private signing key matches. To sign, append the original keystore path and alias to the appropriate command. Enter passwords only in the local signer prompt. The script compares the signed result with the original single signing certificate, verifies the package again and saves successful output under ~/.homefield-updates without overwriting earlier files. Keep the original installation if it reports a mismatch. Multi-signer and key rotation cases require separate review.

Always verify live channels, scores, poster assets and frame pacing on test devices before deployment.
