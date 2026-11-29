#!/usr/bin/env python3
"""Explicit channel release installation; never clears data or changes channels."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import tempfile

from nightly import TAG

PACKAGES = {'main': 'dev.celastrina', 'nightly': 'dev.celastrina.debug'}
ROOT = Path(__file__).resolve().parent.parent


def run(*args):
    # Tool failures may contain device details: do not echo raw output.
    result = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
    if result.returncode:
        raise ValueError('Verification or device command failed; existing installation was not uninstalled.')
    return result.stdout.strip()


def select_release(releases, channel):
    candidates = [r for r in releases if not r.get('draft') and (
        bool(r.get('prerelease')) and TAG.fullmatch(r['tag_name']) if channel == 'nightly'
        else not r.get('prerelease') and re.fullmatch(r'v(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)', r['tag_name']))]
    if not candidates:
        raise ValueError('No published release for selected channel.')
    key = (lambda r: int(TAG.fullmatch(r['tag_name'])[2])) if channel == 'nightly' else (
        lambda r: tuple(map(int, r['tag_name'][1:].split('.'))))
    return max(candidates, key=key)


def install(serial, channel, tag, apk, pin, execute=run):
    if not re.fullmatch('[0-9a-f]{64}', pin):
        raise ValueError('Selected channel certificate pin is unprovisioned or invalid; installation refused.')
    package = PACKAGES[channel]
    match = TAG.fullmatch(tag) if channel == 'nightly' else None
    if channel == 'nightly':
        if not match: raise ValueError('Invalid Nightly release tag.')
        version = f'{match[1]}.{match[2]}-{match[3]}'
        expected_name = f'celastrina-nightly-{version}.apk'
    else:
        if not re.fullmatch(r'v\d+\.\d+\.\d+', tag): raise ValueError('Invalid main release tag.')
        version = tag[1:]
        expected_name = f'celastrina-{version}.apk'
    if apk.name != expected_name: raise ValueError('Unexpected APK asset name.')
    lines = (apk.parent / 'SHA256SUMS').read_text().splitlines()
    entries = [line.split() for line in lines if len(line.split()) == 2 and line.split()[1].lstrip('*') == apk.name]
    if len(entries) != 1 or entries[0][0] != hashlib.sha256(apk.read_bytes()).hexdigest():
        raise ValueError('APK checksum mismatch or missing checksum.')
    cert = execute(str(ROOT / 'scripts/verify-apk-signature.sh'), str(apk)).strip()
    if cert != pin: raise ValueError('APK signing certificate refused.')
    badging = execute('aapt2', 'dump', 'badging', str(apk))
    identity = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    if not identity or identity[1] != package or identity[3] != version or int(identity[2]) <= 0:
        raise ValueError('APK package or version mismatch.')
    if match and identity[2] != match[2]: raise ValueError('Nightly versionCode mismatch.')
    installed = execute('adb', '-s', serial, 'shell', 'pm', 'path', package)
    if installed:
        # Pull only the base APK into a private temporary directory, never app data.
        paths = [line[8:] for line in installed.splitlines() if line.startswith('package:')]
        if not paths: raise ValueError('Cannot verify installed signing certificate.')
        with tempfile.TemporaryDirectory() as folder:
            old = Path(folder) / 'installed.apk'
            execute('adb', '-s', serial, 'pull', paths[0], str(old))
            old_cert = execute(str(ROOT / 'scripts/verify-apk-signature.sh'), str(old)).strip()
        if old_cert != pin:
            raise ValueError('Installed signing key is incompatible. Leave app usable; follow configuration recovery in INSTALL.md before proposing replacement.')
        state = execute('adb', '-s', serial, 'shell', 'dumpsys', 'package', package)
        code = re.search(r'\bversionCode=(\d+)', state)
        if not code or int(code[1]) > int(identity[2]):
            raise ValueError('Installed version is newer or cannot be verified; downgrade refused.')
    result = execute('adb', '-s', serial, 'install', '-r', str(apk))
    if result.strip() != 'Success': raise ValueError('Install failed; no uninstall attempted.')
    state = execute('adb', '-s', serial, 'shell', 'dumpsys', 'package', package)
    if not re.search(r'\bversionCode=' + identity[2] + r'\b', state):
        raise ValueError('Installation reported success but installed version could not be verified.')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('serial')
    parser.add_argument('channel', choices=PACKAGES)
    parser.add_argument('--apk', type=Path)
    parser.add_argument('--tag')
    args = parser.parse_args()
    # Pins are trusted repository data, never obtained from the downloaded release.
    pin_file = ROOT / 'scripts' / f'{args.channel}-certificate.sha256'
    pin = pin_file.read_text().strip() if pin_file.exists() else ''
    if not re.fullmatch('[0-9a-f]{64}', pin):
        raise ValueError('Channel certificate pin is unprovisioned; installation refused.')
    if args.apk:
        if not args.tag: raise ValueError('Local APK requires its published release --tag and adjacent SHA256SUMS.')
        install(args.serial, args.channel, args.tag, args.apk, pin)
        return
    pages = json.loads(run('gh', 'api', '--paginate', '--slurp', 'repos/MasonNight/celastrina/releases?per_page=100'))
    release = select_release([r for page in pages for r in page], args.channel)
    with tempfile.TemporaryDirectory() as folder:
        run('gh', 'release', 'download', release['tag_name'], '--repo', 'MasonNight/celastrina',
            '--pattern', '*.apk', '--pattern', 'SHA256SUMS', '--dir', folder)
        apks = list(Path(folder).glob('*.apk'))
        if len(apks) != 1: raise ValueError('Expected exactly one APK asset.')
        install(args.serial, args.channel, release['tag_name'], apks[0], pin)


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError, json.JSONDecodeError) as error:
        raise SystemExit(str(error))
