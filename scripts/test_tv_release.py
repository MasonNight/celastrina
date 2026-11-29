"""Fake release/TV boundary: no network or device is used."""
import hashlib
import os
from pathlib import Path
import tempfile
import unittest
import tv_release as tv

PIN = 'a' * 64
TAG = 'nightly-2026-11-29-9001-abcdef123456'

class ReleaseTest(unittest.TestCase):
    def test_discovery_keeps_channels_separate(self):
        releases = [dict(tag_name=TAG, prerelease=True), dict(tag_name='v1.2.0', prerelease=False),
                    dict(tag_name='v9.0.0', prerelease=True), dict(tag_name='v8.0.0', draft=True)]
        self.assertEqual(tv.select_release(releases, 'main')['tag_name'], 'v1.2.0')
        self.assertEqual(tv.select_release(releases, 'nightly')['tag_name'], TAG)

    def test_verified_update_and_refusal_leave_other_app_alone(self):
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / 'celastrina-nightly-2026-11-29.9001-abcdef123456.apk'
            apk.write_bytes(b'apk')
            sums = apk.parent / 'SHA256SUMS'
            sums.write_text(hashlib.sha256(b'apk').hexdigest() + '  ' + apk.name + '\n')
            calls = []
            def run(*args):
                calls.append(args)
                if args[0] == 'aapt2':
                    return "package: name='dev.celastrina.debug' versionCode='9001' versionName='2026-11-29.9001-abcdef123456'"
                if args[0].endswith('verify-apk-signature.sh'): return PIN
                if 'path' in args: return ''
                if 'dumpsys' in args: return 'versionCode=9001'
                return 'Success'
            for _ in range(2):
                tv.install('tv', 'nightly', TAG, apk, PIN, run)
            installs = [c for c in calls if 'install' in c]
            self.assertEqual(len(installs), 2)
            self.assertTrue(all('-r' in c for c in installs))
            self.assertFalse(any('uninstall' in c for c in calls))
            self.assertFalse(any('dev.celastrina' == x for c in calls for x in c))
            for bad in ('b' * 64, ''):
                calls.clear()
                with self.assertRaises(ValueError): tv.install('tv', 'nightly', TAG, apk, bad, run)
                self.assertFalse(any('install' in c for c in calls))
            sums.write_text('0' * 64 + '  ' + apk.name + '\n')
            with self.assertRaises(ValueError): tv.install('tv', 'nightly', TAG, apk, PIN, run)

    def test_existing_nightly_update_and_incompatible_key_refusal(self):
        with tempfile.TemporaryDirectory() as folder:
            apk = Path(folder) / 'celastrina-nightly-2026-11-29.9001-abcdef123456.apk'
            apk.write_bytes(b'apk')
            (apk.parent / 'SHA256SUMS').write_text(hashlib.sha256(b'apk').hexdigest() + '  ' + apk.name)
            for scenario in ('compatible', 'wrong-key', 'downgrade', 'wrong-package', 'wrong-version', 'wrong-code'):
                calls = []
                def run(*args):
                    calls.append(args)
                    if args[0] == 'aapt2':
                        package = 'other.app' if scenario == 'wrong-package' else 'dev.celastrina.debug'
                        version = 'wrong' if scenario == 'wrong-version' else '2026-11-29.9001-abcdef123456'
                        code = '42' if scenario == 'wrong-code' else '9001'
                        return f"package: name='{package}' versionCode='{code}' versionName='{version}'"
                    if args[0].endswith('verify-apk-signature.sh'):
                        return 'b' * 64 if scenario == 'wrong-key' and args[1].endswith('installed.apk') else PIN
                    if 'path' in args: return 'package:/data/app/fixture/base.apk'
                    if 'dumpsys' in args: return 'versionCode=' + ('9002' if scenario == 'downgrade' else '9001')
                    return 'Success'
                if scenario == 'compatible':
                    tv.install('tv', 'nightly', TAG, apk, PIN, run)
                    self.assertTrue(any('install' in c and '-r' in c for c in calls))
                else:
                    with self.assertRaises(ValueError): tv.install('tv', 'nightly', TAG, apk, PIN, run)
                    self.assertFalse(any('install' in c for c in calls))
                self.assertFalse(any('uninstall' in c for c in calls))

    @unittest.skipIf(os.name == "nt", "POSIX fake adb executable; shell behavior runs on Linux CI")
    def test_shell_routes_launch_and_removal_to_selected_package(self):
        import subprocess
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            log = root / 'log'
            (root / 'adb').write_text('#!/bin/sh\nprintf "%s\\n" "$*" >> "$COMMAND_LOG"\n')
            (root / 'sleep').write_text('#!/bin/sh\nexit 0\n')
            for name in ('adb', 'sleep'): (root / name).chmod(0o755)
            env = dict(os.environ, PATH=str(root) + ':' + os.environ['PATH'],
                       COMMAND_LOG=str(log), CELASTRINA_ADB_SERIAL='fake-tv',
                       CELASTRINA_TV_LOCK_DIR=str(root / 'lock'))
            script = str(tv.ROOT / 'scripts/tv.sh')
            for channel, package in (('main', 'dev.celastrina'), ('nightly', 'dev.celastrina.debug')):
                log.write_text('')
                result = subprocess.run(['bash', script, '--channel', channel, '--force', 'launch'], env=env, capture_output=True)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertIn('-n ' + package + '/', log.read_text())
            log.write_text('')
            result = subprocess.run(['bash', script, '--channel', 'both', 'remove'], env=env, capture_output=True)
            self.assertNotEqual(result.returncode, 0)
            self.assertEqual(log.read_text(), '')
            result = subprocess.run(['bash', script, '--channel', 'both', 'remove', '--confirm-data-loss'], env=env, capture_output=True)
            self.assertEqual(result.returncode, 0, result.stderr)
            self.assertEqual(log.read_text().splitlines(), ['-s fake-tv uninstall dev.celastrina', '-s fake-tv uninstall dev.celastrina.debug'])
