"""Quiet-period feedback and lossless output across the logging seam."""
import os
from pathlib import Path
import queue
import subprocess
import sys
import tempfile
import threading
import unittest

HELPER = Path(__file__).with_name('check_output.py')


class CheckOutputTest(unittest.TestCase):
    def test_quiet_feedback_is_live_and_only_the_outer_runner_reports_it(self):
        for nested in (False, True):
            with self.subTest(nested=nested), tempfile.TemporaryDirectory() as directory:
                root = Path(directory)
                (root / 'hold').touch()
                (root / 'child.py').write_text(
                    'from pathlib import Path\nimport sys, time\n'
                    'sys.stdout.reconfigure(newline="\\r\\n")\n'
                    'print("started", flush=True)\n'
                    'while Path("hold").exists(): time.sleep(.02)\n'
                    'print("diagnostic", file=sys.stderr, flush=True)\n'
                    'sys.stdout.buffer.write("final café".encode("utf-8"))\n', encoding='utf-8')
                code = (
                    'import sys; sys.stdout.reconfigure(newline="\\r\\n"); '
                    'from pathlib import Path; from check_output import run_logged; '
                    'raise SystemExit(run_logged([' + repr(sys.executable) + ', "child.py"], '
                    'Path("check.log"), cwd=Path.cwd(), label="example", quiet_seconds=.15))')
                environment = dict(os.environ, PYTHONPATH=str(HELPER.parent), PYTHONIOENCODING='utf-8')
                environment.pop('CELASTRINA_PROGRESS_PARENT', None)
                if nested:
                    environment['CELASTRINA_PROGRESS_PARENT'] = '1'
                child = subprocess.Popen([sys.executable, '-B', '-c', code], cwd=root, env=environment,
                                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding='utf-8')
                output = queue.Queue()
                lines = []
                def read():
                    for line in child.stdout:
                        lines.append(line)
                        output.put(line)
                reader = threading.Thread(target=read, daemon=True)
                reader.start()
                try:
                    while output.get(timeout=5).strip() != 'started':
                        pass
                    if nested:
                        with self.assertRaises(queue.Empty):
                            output.get(timeout=.35)
                    else:
                        self.assertIn('example still running — elapsed', output.get(timeout=5))
                    self.assertIsNone(child.poll())
                finally:
                    (root / 'hold').unlink()
                    child.wait(timeout=5)
                    reader.join(timeout=5)
                    child.stdout.close()
                self.assertEqual(child.returncode, 0)
                self.assertIn('diagnostic\n', ''.join(lines))
                self.assertIn(b'diagnostic', (root / 'check.log').read_bytes())
                self.assertTrue(''.join(lines).endswith('final café'))
                self.assertTrue((root / 'check.log').read_bytes().endswith('final café'.encode('utf-8')))


if __name__ == '__main__':
    unittest.main()
