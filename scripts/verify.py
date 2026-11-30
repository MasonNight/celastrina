#!/usr/bin/env python3
"""Select host checks for branch changes and retain results; never drive a device."""
import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import subprocess
import sys
import uuid

from check_output import run_logged


def git(root, *args):
    return subprocess.check_output(['git', *args], cwd=root).decode('utf-8', errors='surrogateescape')


def changes(root, base):
    comparison = git(root, 'merge-base', 'HEAD', base).strip()
    # Include both sides of renames and deletions, plus staged and unstaged work.
    tracked = git(root, 'diff', '--name-only', '--no-renames', '-z', comparison, '--')
    untracked = git(root, 'ls-files', '--others', '--exclude-standard', '-z')
    return comparison, sorted(set(filter(None, (tracked + untracked).split('\0'))))


def selection(paths, all_host=False):
    host = all_host
    scripts = all_host
    device = False
    for path in paths:
        if path.startswith('scripts/'):
            scripts = True
            # Device/release scripts can affect the built or installed app.
            if not Path(path).name.startswith('test_') and path != 'scripts/verify.py':
                host = True
                device = True
        elif path.startswith('docs/') or path in ('AGENTS.md', 'LICENSE'):
            continue
        else:
            # Includes INSTALL.md, README.md and GLOSSARY.md, which Gradle tests read.
            host = scripts = device = True
    return host, scripts, device


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--base', default='origin/main', help='compare from this ref’s merge base (default: origin/main)')
    parser.add_argument('--all-host', action='store_true', help='run every host check, as CI does')
    parser.add_argument('--plan', action='store_true', help='print selection without running checks or writing reports')
    args = parser.parse_args()
    root = Path(__file__).resolve().parent.parent
    try:
        head = git(root, 'rev-parse', 'HEAD').strip()
        comparison, paths = changes(root, args.base)
        dirty = bool(git(root, 'status', '--porcelain', '--untracked-files=normal'))
    except subprocess.CalledProcessError:
        print('Cannot identify changes. Fetch the base ref or pass --base REF.', file=sys.stderr)
        return 2
    host, scripts, device = selection(paths, args.all_host)
    commands = []
    if scripts:
        commands.append(('script-tests', [sys.executable, '-B', '-m', 'unittest', 'discover', '-s', 'scripts', '-p', 'test_*.py']))
    if host:
        commands.append(('host-check', [sys.executable, '-B', 'scripts/host-check.py']))
    pending = ['Run isolated debug and minified release device checks; see docs/agents/emulator.md.'] if device else []
    report = dict(head=head, dirty=dirty, base=args.base, merge_base=comparison, paths=paths,
                  checks=[dict(name=name, command=command, outcome='not-run') for name, command in commands],
                  device_checks=pending, status='planned')
    print(f'Source: {head} (dirty: {dirty}); base: {comparison}')
    for check in report['checks']:
        print(f"Selected: {check['name']}: {' '.join(check['command'])}")
    if not commands:
        print('No host checks selected; review documentation links and instructions manually.')
    for obligation in pending:
        print('DEVICE CHECKS REQUIRED, NOT RUN: ' + obligation)
    if args.plan:
        return 0
    directory = root / 'build' / 'verification' / (datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ') + '-' + uuid.uuid4().hex[:8])
    directory.mkdir(parents=True)
    result_path = directory / 'result.json'
    def save():
        result_path.write_text(json.dumps(report, indent=2, ensure_ascii=True) + '\n', encoding='utf-8')
    report['status'] = 'running'
    save()
    failed = False
    try:
        for check in report['checks']:
            log = directory / (check['name'] + '.log')
            check['log'] = str(log.relative_to(root))
            print(f"Running {check['name']}; log: {log}", flush=True)
            check['outcome'] = 'running'
            save()
            try:
                code = run_logged(check['command'], log, cwd=root, label=check['name'])
                check.update(exit_code=code, outcome='passed' if code == 0 else 'failed')
            except OSError as error:
                print(str(error), file=sys.stderr, flush=True)
                check['outcome'] = 'failed'
                with log.open('a', encoding='utf-8') as output:
                    output.write(str(error) + '\n')
            failed |= check['outcome'] == 'failed'
            print(f"{check['name']}: {check['outcome']}", flush=True)
            if check['outcome'] == 'failed':
                if check['name'] == 'host-check':
                    print('For JDK/SDK prerequisites, see docs/agents/build-machine.md.')
            save()
        report['status'] = 'failed' if failed else ('host-passed-device-pending' if pending else 'host-passed' if commands else 'manual-review-required')
    except KeyboardInterrupt:
        for check in report['checks']:
            if check['outcome'] == 'running':
                check['outcome'] = 'interrupted'
        report['status'] = 'interrupted'
        return 130
    finally:
        save()
        print(f"Verification: {report['status']}; report: {result_path}")
    return 1 if failed else 0


if __name__ == '__main__':
    sys.exit(main())
