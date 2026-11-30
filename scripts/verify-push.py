#!/usr/bin/env python3
"""Verify the exact clean HEAD before pushing, retaining a receipt and command logs."""
import argparse
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parent.parent


def git(*args):
    return subprocess.check_output(['git', *args], cwd=ROOT, text=True).strip()


def clean_head():
    if git('status', '--porcelain', '--untracked-files=normal'):
        raise ValueError('Commit or stash changes before verification; only a clean commit can be verified.')
    return git('rev-parse', 'HEAD')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--hook', action='store_true', help='validate Git pre-push ref updates from stdin')
    parser.add_argument('--force', action='store_true', help='rerun even when this commit has a passing receipt')
    args = parser.parse_args()
    if args.hook:
        updates = [line.split() for line in sys.stdin if line.strip()]
        commits = [git('rev-parse', local_sha + '^{commit}')
                   for _, local_sha, _, _ in updates if set(local_sha) != {'0'}]
        if not commits:
            return 0  # Deletions have no source commit to verify.
        if any(commit != git('rev-parse', 'HEAD') for commit in commits):
            raise ValueError('Push only the checked-out commit; check out other source commits to verify them first.')
    head = clean_head()
    folder = ROOT / 'build' / 'push-check' / head
    receipt = folder / 'passed.json'
    if receipt.exists() and not args.force:
        result = json.loads(receipt.read_text())
        if result.get('commit') == head and result.get('status') == 'passed':
            print(f'Using passing verification for {head}: {receipt}')
            return 0
    folder.mkdir(parents=True, exist_ok=True)
    receipt.unlink(missing_ok=True)
    commands = [
        [sys.executable, '-B', '-m', 'unittest', 'discover', '-s', 'scripts', '-p', 'test_*.py'],
        [sys.executable, '-B', 'scripts/host-check.py'],
    ]
    # Git exports repository-local variables to hooks. Tests create temporary repositories;
    # keep those variables from redirecting their Git commands into the pushed checkout.
    git_environment = set(git('rev-parse', '--local-env-vars').splitlines())
    verification_env = {key: value for key, value in os.environ.items() if key not in git_environment}
    for index, command in enumerate(commands, 1):
        log_path = folder / f'{index}.log'
        print(f'Running {" ".join(command)}; log: {log_path}', flush=True)
        with log_path.open('w') as log:
            code = subprocess.run(command, cwd=ROOT, env=verification_env, stdout=log, stderr=subprocess.STDOUT).returncode
        if code:
            print(f'Verification failed (exit {code}); see {log_path}', file=sys.stderr)
            return code
    if clean_head() != head:
        raise ValueError('HEAD changed during verification; no receipt written.')
    receipt.write_text(json.dumps({
        'commit': head, 'status': 'passed', 'commands': commands,
        'completed_at': datetime.now(timezone.utc).isoformat(),
    }, indent=2) + '\n')
    print(f'Verified {head}: {receipt}')
    return 0


if __name__ == '__main__':
    try:
        sys.exit(main())
    except (ValueError, OSError, subprocess.CalledProcessError) as error:
        sys.exit(str(error))
