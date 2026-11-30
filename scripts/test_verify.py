"""Change selection and public verification CLI failure reporting."""
import importlib.util
import json
import queue
import threading
import sys
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).with_name('verify.py')
sys.path.insert(0, str(SCRIPT.parent))
spec = importlib.util.spec_from_file_location('verify', SCRIPT)
verify = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verify)


class VerifyTest(unittest.TestCase):
    def test_conservative_selection(self):
        for path in ('core/src/main/Failover.kt', 'app/src/main/Player.kt',
                     'build.gradle.kts', 'gradle/libs.versions.toml',
                     'test-extension/src/Fixture.kt', 'INSTALL.md', 'README.md', 'GLOSSARY.md', 'unknown'):
            with self.subTest(path=path):
                self.assertEqual(verify.selection([path]), (True, True, True))
        self.assertEqual(verify.selection(['scripts/test_tv_apps.py']), (False, True, False))
        self.assertEqual(verify.selection(['scripts/tv.sh']), (True, True, True))
        self.assertEqual(verify.selection(['docs/agents/emulator.md']), (False, False, False))
        self.assertEqual(verify.selection([], all_host=True), (True, True, False))

    def test_cli_streams_gradle_before_exit_and_retains_output_once(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'scripts').mkdir()
            # The CLI must exercise a real suite: newer Python fails empty discovery.
            (root / 'scripts/test_fixture.py').write_text(
                'import unittest\nclass FixtureTest(unittest.TestCase):\n'
                '    def test_ready(self): self.assertTrue(True)\n', encoding='utf-8')
            for name in ('verify.py', 'host-check.py', 'check_output.py'):
                shutil.copyfile(SCRIPT.with_name(name), root / 'scripts' / name)
            (root / 'gradlew').write_text(
                '#!/bin/sh\necho live-gradle\nwhile [ -f hold ]; do sleep 0.1; done\nexit 7\n')
            (root / 'gradlew').chmod(0o755)
            (root / 'gradlew.bat').write_text(
                '@echo off\necho live-gradle\n:wait\nif exist hold goto wait\nexit /b 7\n')
            for arguments in (('init',), ('config', 'user.email', 'test@example.invalid'),
                              ('config', 'user.name', 'Test'), ('add', '.'), ('commit', '-m', 'base')):
                subprocess.run(['git', *arguments], cwd=root, check=True, capture_output=True)
            (root / 'hold').touch()
            child = subprocess.Popen([sys.executable, '-B', 'scripts/verify.py', '--base', 'HEAD', '--all-host'],
                                     cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
            output = queue.Queue()
            lines = []
            def read():
                for line in child.stdout:
                    lines.append(line)
                    output.put(line)
            reader = threading.Thread(target=read, daemon=True)
            reader.start()
            try:
                while output.get(timeout=10).strip() != 'live-gradle':
                    pass
                self.assertIsNone(child.poll())
                host_log = next((root / 'build/host-check').glob('*.log'))
                self.assertIn('live-gradle', host_log.read_text())
            finally:
                (root / 'hold').unlink()
                child.wait(timeout=10)
                reader.join(timeout=5)
                child.stdout.close()
            self.assertEqual(child.returncode, 1)
            self.assertEqual(lines.count('live-gradle\n'), 1)
            result = json.loads(next((root / 'build/verification').glob('*/result.json')).read_text())
            self.assertEqual(result['checks'][1]['exit_code'], 7)
            self.assertIn('live-gradle', (root / result['checks'][1]['log']).read_text())

    def test_cli_includes_branch_dirty_untracked_and_deleted_changes_and_retains_failures(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            def git(*args):
                return subprocess.check_output(['git', *args], cwd=root, stderr=subprocess.STDOUT)
            git('init')
            git('config', 'user.email', 'test@example.invalid')
            git('config', 'user.name', 'Test')
            (root / 'scripts').mkdir()
            # The CLI must exercise a real suite: newer Python fails empty discovery.
            (root / 'scripts/test_fixture.py').write_text(
                'import unittest\nclass FixtureTest(unittest.TestCase):\n'
                '    def test_ready(self): self.assertTrue(True)\n', encoding='utf-8')
            shutil.copyfile(SCRIPT, root / 'scripts/verify.py')
            helper = SCRIPT.with_name('check_output.py')
            if helper.exists():
                shutil.copyfile(helper, root / 'scripts/check_output.py')
            (root / 'scripts/host-check.py').write_text('raise SystemExit(7)\n')
            (root / 'deleted').touch()
            (root / 'staged').touch()
            git('add', '.')
            git('commit', '-m', 'base')
            git('branch', 'base')
            (root / 'committed').touch()
            git('add', '.')
            git('commit', '-m', 'change')
            (root / 'deleted').unlink()
            (root / 'staged').write_text('change')
            git('add', 'staged')
            (root / 'untracked').touch()
            def run(*args):
                return subprocess.run([sys.executable, '-B', 'scripts/verify.py', *args], cwd=root,
                                      capture_output=True, text=True, timeout=20)
            planned = run('--base', 'base', '--plan')
            self.assertEqual(planned.returncode, 0, planned.stderr)
            self.assertFalse((root / 'build').exists())
            result = run('--base', 'base')
            self.assertEqual(result.returncode, 1, result.stdout + result.stderr)
            report = json.loads(next((root / 'build/verification').glob('*/result.json')).read_text())
            self.assertEqual(report['paths'], ['committed', 'deleted', 'staged', 'untracked'])
            self.assertTrue(report['dirty'])
            self.assertEqual(report['status'], 'failed')
            self.assertEqual(report['checks'][1]['exit_code'], 7)
            self.assertTrue(report['device_checks'])
            self.assertEqual(run('--base', 'missing').returncode, 2)
            (root / 'scripts/host-check.py').write_text('raise SystemExit(0)\n')
            passed = run('--base', 'base', '--all-host')
            self.assertEqual(passed.returncode, 0, passed.stdout + passed.stderr)
            self.assertIn('host-passed-device-pending', passed.stdout)
            self.assertEqual(len(list((root / 'build/verification').glob('*/result.json'))), 2)


if __name__ == '__main__':
    unittest.main()
