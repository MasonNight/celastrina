"""Exercise the real push gate in temporary Git repos with controlled verification commands."""
import json
import os
from pathlib import Path
import shutil
import shlex
import subprocess
import sys
import tempfile
import unittest

SCRIPTS = Path(__file__).parent


class VerifyPushTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / 'checkout'
        self.root.mkdir()
        self.git('init', '-b', 'main')
        self.git('config', 'user.name', 'Verification test')
        self.git('config', 'user.email', 'verification@example.invalid')
        self.git('config', 'commit.gpgsign', 'false')
        self.git('config', 'core.hooksPath', str(Path(self.temp.name) / 'empty-hooks'))
        (self.root / 'scripts').mkdir()
        for name in ('verify-push.py', 'install-hooks.py'):
            shutil.copyfile(SCRIPTS / name, self.root / 'scripts' / name)
        (self.root / '.githooks').mkdir()
        shutil.copyfile(SCRIPTS.parent / '.githooks/pre-push', self.root / '.githooks/pre-push')
        (self.root / '.githooks/pre-push').chmod(0o755)
        (self.root / '.gitignore').write_text('/build/\n__pycache__/\n')
        (self.root / 'scripts/test_probe.py').write_text(
            'from pathlib import Path\nimport unittest\n'
            'class Probe(unittest.TestCase):\n'
            ' def test_probe(self):\n'
            '  p=Path("build/script-runs"); p.parent.mkdir(exist_ok=True)\n'
            '  p.write_text(p.read_text()+"run\\n" if p.exists() else "run\\n")\n')
        (self.root / 'scripts/host-check.py').write_text(
            'from pathlib import Path\nimport os,sys\n'
            'p=Path("build/host-runs"); p.parent.mkdir(exist_ok=True)\n'
            'p.write_text(p.read_text()+"run\\n" if p.exists() else "run\\n")\n'
            'sys.exit(int(os.environ.get("CELASTRINA_TEST_HOST_EXIT", "0")))\n')
        self.commit()

    def git(self, *args, cwd=None):
        return subprocess.check_output(['git', *args], cwd=cwd or self.root, text=True, stderr=subprocess.PIPE).strip()

    def commit(self):
        self.git('add', '.')
        self.git('commit', '-m', 'test commit')
        return self.git('rev-parse', 'HEAD')

    def gate(self, *args, input=None, fail=False):
        return subprocess.run([sys.executable, '-B', 'scripts/verify-push.py', *args], cwd=self.root,
                              input=input, text=True, capture_output=True,
                              env={**os.environ, 'CELASTRINA_TEST_HOST_EXIT': '7' if fail else '0'})

    def test_receipt_reuse_force_failure_and_commit_change(self):
        first = self.git('rev-parse', 'HEAD')
        result = self.gate()
        self.assertEqual(0, result.returncode, result.stderr)
        receipt = self.root / 'build/push-check' / first / 'passed.json'
        self.assertEqual(first, json.loads(receipt.read_text())['commit'])
        self.assertEqual(0, self.gate(fail=True).returncode, 'same commit should reuse its receipt')
        self.assertEqual('run\n', (self.root / 'build/host-runs').read_text())
        self.assertEqual(7, self.gate('--force', fail=True).returncode)
        self.assertFalse(receipt.exists(), 'a failed forced run must invalidate the old receipt')
        self.assertEqual(0, self.gate().returncode)
        (self.root / 'change.txt').write_text('new commit')
        second = self.commit()
        self.assertNotEqual(first, second)
        self.assertEqual(7, self.gate(fail=True).returncode, 'a new commit must rerun verification')
        self.assertFalse((self.root / 'build/push-check' / second / 'passed.json').exists())

    def test_dirty_checkout_rejected_even_with_receipt(self):
        self.assertEqual(0, self.gate().returncode)
        (self.root / 'scripts/test_probe.py').write_text('changed')
        result = self.gate()
        self.assertNotEqual(0, result.returncode)
        self.assertIn('clean commit', result.stderr)
        self.git('restore', 'scripts/test_probe.py')
        (self.root / 'untracked.txt').write_text('new file')
        self.assertNotEqual(0, self.gate().returncode)

    def test_hook_checks_source_commit_and_allows_deletions(self):
        old = self.git('rev-parse', 'HEAD')
        (self.root / 'change.txt').write_text('new commit')
        head = self.commit()
        zeros = '0' * 40
        update = lambda sha: f'refs/heads/main {sha} refs/heads/main {zeros}\n'
        self.assertEqual(0, self.gate('--hook', input=update(head)).returncode)
        result = self.gate('--hook', input=update(old))
        self.assertNotEqual(0, result.returncode)
        self.assertIn('checked-out commit', result.stderr)
        self.assertEqual(0, self.gate('--hook', input=update(zeros)).returncode)

    def install(self):
        return subprocess.run([sys.executable, '-B', 'scripts/install-hooks.py'], cwd=self.root,
                              capture_output=True, text=True)

    def test_installed_hook_blocks_real_push_and_leaves_sibling_worktree_unchanged(self):
        self.git('config', '--unset', 'core.hooksPath')
        sibling = Path(self.temp.name) / 'sibling'
        self.git('worktree', 'add', '-b', 'sibling', str(sibling))
        result = self.install()
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual('.githooks', self.git('config', '--get', 'core.hooksPath'))
        inherited = subprocess.run(['git', 'config', '--get', 'core.hooksPath'], cwd=sibling, capture_output=True)
        self.assertNotEqual(0, inherited.returncode, 'hook must be scoped to this worktree')
        remote = Path(self.temp.name) / 'remote.git'
        self.git('init', '--bare', str(remote))
        self.git('remote', 'add', 'test', str(remote))
        push = subprocess.run(['git', 'push', 'test', 'HEAD:refs/heads/main'], cwd=self.root,
                              env={**os.environ, 'CELASTRINA_TEST_HOST_EXIT': '7'}, capture_output=True, text=True)
        self.assertNotEqual(0, push.returncode, push.stderr)
        self.assertIn('Verification failed', push.stderr)
        self.assertEqual(0, self.gate().returncode)
        # Exercise the Windows-style installation where only `python` launches Python 3.
        tools = Path(self.temp.name) / 'tools'
        tools.mkdir()
        fallback_marker = Path(self.temp.name) / 'fallback-used'
        for name, body in {
            'python3': 'exit 127',
            'python': f'echo fallback >> {shlex.quote(fallback_marker.as_posix())}\n'
                      f'exec {shlex.quote(Path(sys.executable).as_posix())} "$@"',
        }.items():
            launcher = tools / name
            launcher.write_text('#!/bin/sh\n' + body + '\n')
            launcher.chmod(0o755)
        push = subprocess.run(['git', 'push', 'test', 'HEAD:refs/heads/main'], cwd=self.root,
                              env={**os.environ, 'PATH': str(tools) + os.pathsep + os.environ['PATH']},
                              capture_output=True, text=True)
        self.assertEqual(0, push.returncode, push.stderr)
        self.assertTrue(fallback_marker.exists(), 'hook should find Python 3 via python')
        self.assertEqual(self.git('rev-parse', 'HEAD'), self.git('--git-dir', str(remote), 'rev-parse', 'main'))

    def test_install_preserves_existing_custom_hook(self):
        result = self.install()
        self.assertNotEqual(0, result.returncode)
        self.assertIn('custom hooksPath', result.stderr)
        self.git('config', '--unset', 'core.hooksPath')
        hook = Path(self.git('rev-parse', '--git-path', 'hooks/pre-push'))
        if not hook.is_absolute():
            hook = self.root / hook
        hook.parent.mkdir(parents=True, exist_ok=True)
        hook.write_text('#!/bin/sh\nexit 0\n')
        result = self.install()
        self.assertNotEqual(0, result.returncode)
        self.assertIn('existing pre-push', result.stderr)
        self.assertEqual('#!/bin/sh\nexit 0\n', hook.read_text())


if __name__ == '__main__':
    unittest.main()
