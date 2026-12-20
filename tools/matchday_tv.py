"""Package the standalone TV app. No network installer, signing credentials or APKs in git."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
TV = ROOT / "tvapp"
APP = "com.gathin.homefieldtv.matchday"
LABEL = "Homefield Matchday"


def run(*args, capture=False):
    result = subprocess.run([str(a) for a in args], cwd=TV, check=True,
                            stdout=subprocess.PIPE if capture else None, text=True)
    return result.stdout


def tool(name):
    root = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if not root:
        raise SystemExit("Set ANDROID_HOME to your Android SDK directory.")
    suffix = (".bat" if name == "apksigner" else ".exe") if os.name == "nt" else ""
    for d in sorted((Path(root) / "build-tools").glob("*"), reverse=True):
        if (d / (name + suffix)).is_file():
            return d / (name + suffix)
    raise SystemExit("Android SDK build-tools missing: " + name)


def verify(apk, code):
    info = run(tool("aapt"), "dump", "badging", apk, capture=True)
    if f"package: name='{APP}' versionCode='{code}'" not in info or not any(s in info for s in (f"application-label:'{LABEL}'", f"application: label='{LABEL}'")):
        raise SystemExit("Wrong app identity, label or version. Stopping.")
    manifest = run(tool("aapt"), "dump", "xmltree", apk, "AndroidManifest.xml", capture=True)
    for suffix in (".cards", ".setup", ".permission.READ_CHANNEL_CARDS", ".action.PLAY_CHANNEL"):
        if APP + suffix not in manifest or APP.removesuffix(".matchday") + suffix in manifest:
            raise SystemExit("Manifest conflict: " + suffix)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check-only", action="store_true", help="Build and inspect without creating any signing key")
    parser.add_argument("--create-key", action="store_true", help="First standalone install only")
    args = parser.parse_args()
    directory = Path.home() / "HomefieldMatchday"
    key = directory / "matchday.p12"
    if not args.check_only and key.exists() == args.create_key:
        raise SystemExit("Key already exists. Omit --create-key." if key.exists() else
                         "Restore your original matchday.p12, or use --create-key only for first install.")
    code = int(time.time())
    gradle = ["bash", "gradlew"] if os.name != "nt" else ["java", "-classpath",
              "gradle/wrapper/gradle-wrapper.jar", "org.gradle.wrapper.GradleWrapperMain"]
    run(*gradle, "--no-daemon", "-PmatchdayInstall=true", f"-PmatchdayCode={code}", ":app:assembleRelease")
    unsigned = TV / "app/build/outputs/apk/release/app-release-unsigned.apk"
    verify(unsigned, code)
    if args.check_only:
        print("Standalone release identity verified. No key created or APK published.")
        return
    directory.mkdir(mode=0o700, exist_ok=True)
    if args.create_key:
        run("keytool", "-genkeypair", "-alias", "matchday", "-keystore", key, "-storetype", "PKCS12",
            "-keyalg", "RSA", "-keysize", "3072", "-validity", "10950", "-dname", "CN=Homefield Matchday")
    with tempfile.TemporaryDirectory(dir=directory) as tmp:
        apk = Path(tmp) / f"homefield-{code}.apk"
        run(tool("apksigner"), "sign", "--ks", key, "--ks-key-alias", "matchday", "--out", apk, unsigned)
        run(tool("apksigner"), "verify", "--verbose", "--print-certs", apk)
        verify(apk, code)
        data = {"name": "4.98 Matchday", "code": code, "file": apk.name, "size": apk.stat().st_size,
                "sha256": hashlib.sha256(apk.read_bytes()).hexdigest(), "notes": "Homefield Matchday TV"}
        out = directory / str(code)
        out.mkdir()
        shutil.move(str(apk), out / apk.name)
        (out / "update.json").write_text(json.dumps(data), encoding="utf-8")
        print("Transfer only this APK for first install:", out / apk.name)
        print("Keep your signing key private and backed up:", key)


if __name__ == "__main__":
    main()
