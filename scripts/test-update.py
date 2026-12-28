#!/usr/bin/env python3
"""Exercise the real Android upgrade gate with disposable, data-free, signed APKs."""

import hashlib
import os
from pathlib import Path
import secrets
import subprocess
import sys
import tempfile
import unittest


VERIFY = Path(__file__).resolve().with_name("verify-update.py")
SDK = Path(os.environ["ANDROID_HOME"])
TOOLS = SDK / "build-tools" / "35.0.0"
PLATFORM = SDK / "platforms" / "android-36" / "android.jar"


class UpdateGateTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        directory = tempfile.TemporaryDirectory(prefix="tdz-apk-")
        cls.addClassCleanup(directory.cleanup)
        cls.root = Path(directory.name)
        # Only subprocesses creating these synthetic packages receive the throwaway passphrase.
        env = dict(os.environ, TDZ_FIXTURE_PASS=secrets.token_hex(24))
        for alias in ("original", "different"):
            store = cls.root / (alias + ".p12")
            subprocess.run([
                "keytool", "-genkeypair", "-alias", "fixture", "-keyalg", "RSA",
                "-keysize", "2048", "-validity", "1", "-dname", "CN=Test fixture",
                "-storetype", "PKCS12", "-keystore", store, "-storepass:env", "TDZ_FIXTURE_PASS"
            ], env=env, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)

        def apk(label, code, package="com.datazone.tooth.debug", key="original"):
            manifest = cls.root / "AndroidManifest.xml"
            manifest.write_text(
                '<manifest xmlns:android="http://schemas.android.com/apk/res/android" '
                f'package="{package}" android:versionCode="{code}" android:versionName="1.0.{code}">'
                '<uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/>'
                '<application android:hasCode="false"/></manifest>', encoding="utf-8"
            )
            path = cls.root / (label + ".apk")
            subprocess.run([TOOLS / "aapt2", "link", "--manifest", manifest,
                            "-I", PLATFORM, "-o", path], check=True)
            if key is not None:
                subprocess.run([
                    TOOLS / "apksigner", "sign", "--ks", cls.root / (key + ".p12"),
                    "--ks-pass", "env:TDZ_FIXTURE_PASS", path
                ], env=env, check=True)
            return path

        cls.old = apk("old", 1)
        cls.new = apk("new", 2)
        cls.other_package = apk("other-package", 2, "com.datazone.tooth.evaluation")
        cls.other_key = apk("other-key", 2, key="different")
        cls.unsigned = apk("unsigned", 2, key=None)

    def run_gate(self, original, candidate, expected=None):
        digest = expected or hashlib.sha256(candidate.read_bytes()).hexdigest()
        return subprocess.run(
            [sys.executable, VERIFY, original, candidate, digest],
            capture_output=True, text=True, timeout=30
        )

    def test_higher_version_same_identity(self):
        result = self.run_gate(self.old, self.new)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("Verified com.datazone.tooth.debug 1.0.2 (2)", result.stdout)

    def test_wrong_hash(self):
        result = self.run_gate(self.old, self.new, hashlib.sha256(self.old.read_bytes()).hexdigest())
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("SHA-256 does not match", result.stderr)

    def test_downgrade_and_replay(self):
        for candidate in (self.old, self.new):
            with self.subTest(candidate=candidate.name):
                result = self.run_gate(self.new, candidate)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("higher Android version code", result.stderr)

    def test_other_installation(self):
        result = self.run_gate(self.old, self.other_package)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Package differs", result.stderr)

    def test_other_signer(self):
        result = self.run_gate(self.old, self.other_key)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Signing certificate differs", result.stderr)

    def test_unsigned(self):
        result = self.run_gate(self.old, self.unsigned)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Update verification failed", result.stderr)


if __name__ == "__main__":
    unittest.main()
