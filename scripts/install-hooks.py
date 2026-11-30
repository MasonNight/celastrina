#!/usr/bin/env python3
"""Install the repository pre-push hook for this worktree, preserving existing custom hooks."""
from pathlib import Path
import subprocess


def git(*args):
    return subprocess.check_output(['git', *args], text=True).strip()


def main():
    root = Path(git('rev-parse', '--show-toplevel'))
    current = subprocess.run(['git', 'config', '--get', 'core.hooksPath'], capture_output=True, text=True).stdout.strip()
    if current and current != '.githooks':
        raise SystemExit('A custom hooksPath is already configured; integrate its pre-push hook manually.')
    existing = Path(git('rev-parse', '--git-path', 'hooks/pre-push'))
    if not current and existing.exists():
        raise SystemExit('An existing pre-push hook is installed; integrate it manually before changing hooksPath.')
    if not (root / '.githooks/pre-push').is_file():
        raise SystemExit('Tracked .githooks/pre-push is missing.')
    # Worktree-specific configuration leaves other checkouts untouched.
    if git('config', '--local', '--get', 'core.bare') == 'true':
        raise SystemExit('Install hooks in a working checkout, not a bare repository.')
    worktree = subprocess.run(['git', 'config', '--local', '--get', 'core.worktree'], capture_output=True, text=True)
    if worktree.returncode == 0:
        raise SystemExit('Explicit core.worktree configuration needs manual worktree-config migration.')
    subprocess.run(['git', 'config', 'extensions.worktreeConfig', 'true'], check=True)
    subprocess.run(['git', 'config', '--worktree', 'core.hooksPath', '.githooks'], check=True)
    print('Installed pre-push verification for this worktree.')


if __name__ == '__main__':
    main()
