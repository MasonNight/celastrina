"""Public CLI lifecycle checks; fake Gradle records calls and holds the checkout."""
import os
import queue
import threading
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import unittest

SCRIPT = Path(__file__).with_name('host-check.py')


class HostCheckTest(unittest.TestCase):
    def test_contention_failure_cleanup_and_independent_checkouts(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            for name in ('one', 'two'):
                checkout = root / name
                (checkout / 'scripts').mkdir(parents=True)
                shutil.copyfile(SCRIPT, checkout / 'scripts/host-check.py')
                helper = SCRIPT.with_name('check_output.py')
                if helper.exists():
                    shutil.copyfile(helper, checkout / 'scripts/check_output.py')
                (checkout / 'gradlew').write_text(
                    '#!/bin/sh\necho "$@"\necho live-gradle\necho started > started\n'
                    'while [ -f hold ]; do sleep 0.1; done\nexit 7\n')
                (checkout / 'gradlew').chmod(0o755)
                (checkout / 'gradlew.bat').write_text(
                    '@echo off\necho %*\necho live-gradle\necho started > started\n'
                    ':wait\nif exist hold goto wait\nexit /b 7\n')
            one, two = root / 'one', root / 'two'
            def run(checkout, *args):
                return subprocess.run([sys.executable, str(checkout / 'scripts/host-check.py'), *args],
                                      capture_output=True, text=True, timeout=10)
            (one / 'hold').touch()
            first = subprocess.Popen([sys.executable, str(one / 'scripts/host-check.py')],
                                     stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True)
            output = queue.Queue()
            reader = threading.Thread(target=lambda: [output.put(line) for line in first.stdout], daemon=True)
            reader.start()
            try:
                while 'live-gradle' not in output.get(timeout=5):
                    pass
                self.assertIsNone(first.poll(), 'Output must arrive before Gradle exits')
                deadline = time.monotonic() + 5
                while not (one / 'started').exists() and time.monotonic() < deadline:
                    time.sleep(.05)
                self.assertTrue((one / 'started').exists())
                blocked = run(one)
                self.assertEqual(blocked.returncode, 2, blocked.stderr)
                if os.name != 'nt':
                    first.send_signal(signal.SIGTERM)
                    self.assertEqual(run(one).returncode, 2)
                self.assertIn('already running', blocked.stderr)
                self.assertEqual(run(two, '--build-logic').returncode, 7)
            finally:
                (one / 'hold').unlink()
                first.wait(timeout=10)
                reader.join(timeout=5)
                first.stdout.close()
                first.stderr.close()
            self.assertEqual(first.returncode, 7)
            self.assertEqual(run(one, '--build-logic').returncode, 7)
            logs = list((one / 'build/host-check').glob('*.log'))
            self.assertEqual(len(logs), 2)
            self.assertTrue(any(':build-logic:check' in p.read_text() for p in logs))
            self.assertTrue(any('check --console=plain' in p.read_text() for p in logs))


if __name__ == '__main__':
    unittest.main()
