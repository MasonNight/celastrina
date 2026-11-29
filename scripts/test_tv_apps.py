"""Exercise the TV command interface without touching a household device."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

SCRIPT = Path(__file__).with_name('tv.sh').resolve()


@unittest.skipIf(os.name == "nt", "POSIX fake adb executable; shell behavior runs on Linux CI")
class AppsCommandsTest(unittest.TestCase):
    def run_command(self, command, *, fail=False, busy=False, fail_home=False, already_open=False, asleep=False, stuck=False, delayed=False):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            adb = root / 'adb'
            adb.write_text('''#!/usr/bin/env python3
import os, sys
from pathlib import Path
args = ' '.join(sys.argv[1:])
with open(os.environ['COMMAND_LOG'], 'a') as log:
    log.write(args + '\\n')
if 'KEYCODE_WAKEUP' in args:
    Path(os.environ['COMMAND_LOG'] + '.awake').touch()
if 'dumpsys power' in args:
    asleep = os.environ.get('ASLEEP') == '1' and not Path(os.environ['COMMAND_LOG'] + '.awake').exists()
    print('Display Power: state=' + ('OFF' if asleep else 'ON'))
if 'media_session' in args and os.environ.get('BUSY') == '1':
    print('package=other.app\\nstate=PlaybackState {state=3,')
if 'date +%s' in args: print('1000')
if 'amzn://apps/android?a_lib' in args:
    # Fire OS's trampoline never draws a window for am start -W to observe.
    if ' -W ' in ' ' + args + ' ': sys.exit('Proxy activity does not draw a window')
    if os.environ.get('FAIL_APPS') == '1':
        print('Error: Activity class does not exist.')
        sys.exit(1)
if 'android.intent.category.HOME' in args and os.environ.get('FAIL_HOME') == '1':
    print('Error: Activity class does not exist.')
if 'amzn://apps/android?a_lib' in args:
    Path(os.environ['COMMAND_LOG'] + '.opened').touch()
if 'dumpsys activity activities' in args:
    count_file = Path(os.environ['COMMAND_LOG'] + '.polls')
    count = int(count_file.read_text()) + 1 if count_file.exists() else 1
    count_file.write_text(str(count))
    ready = (os.environ.get('ALREADY_OPEN') == '1' or
             (Path(os.environ['COMMAND_LOG'] + '.opened').exists() and os.environ.get('STUCK') != '1'
              and (os.environ.get('DELAYED') != '1' or count >= 4)))
    activity = 'com.amazon.venezia/.grid.AppsGridLauncherActivity' if ready else 'other.app/.UnexpectedActivity'
    print('mResumedActivity: ActivityRecord{' + activity + '}')
if 'screencap' in args: sys.stdout.buffer.write(b'\\x89PNG\\r\\n\\x1a\\nfixture')
''')
            adb.chmod(0o755)
            env = dict(os.environ, PATH=f'{root}:{os.environ["PATH"]}',
                       CELASTRINA_ADB_SERIAL='test-tv', CELASTRINA_TV_LOCK_DIR=str(root / 'lock'),
                       COMMAND_LOG=str(root / 'commands'), FAIL_APPS=str(int(fail)), BUSY=str(int(busy)), FAIL_HOME=str(int(fail_home)), ALREADY_OPEN=str(int(already_open)), ASLEEP=str(int(asleep)), STUCK=str(int(stuck)), DELAYED=str(int(delayed)))
            out = root / 'tile.png'
            args = ['bash', str(SCRIPT), command]
            if command == 'tile-shot':
                args.append(str(out))
            result = subprocess.run(args, env=env, capture_output=True, text=True, timeout=20)
            log = (root / 'commands').read_text() if (root / 'commands').exists() else ''
            return result, log, out.read_bytes() if out.exists() else b'', (root / 'lock').exists()

    def test_apps_uses_the_discovered_activity_without_keys(self):
        result, log, _, locked = self.run_command('apps')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn('com.amazon.venezia/.deeplink.UriMatchActivity', log)
        self.assertIn('amzn://apps/android?a_lib', log)
        self.assertNotIn('keyevent', log)
        self.assertFalse(locked)

    def test_tile_shot_saves_png_then_returns_home(self):
        result, log, data, locked = self.run_command('tile-shot')
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(data.startswith(b'\x89PNG\r\n\x1a\n'))
        self.assertLess(log.index('screencap'), log.index('android.intent.category.HOME'))
        self.assertNotIn('keyevent', log)
        self.assertFalse(locked)

    def test_missing_activity_fails_clearly_without_keys(self):
        for command in ('apps', 'tile-shot'):
            with self.subTest(command=command):
                result, log, _, locked = self.run_command(command, fail=True)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn('Could not open Your Apps & Channels', result.stderr)
                self.assertNotIn('keyevent', log)
                self.assertFalse(locked)

    def test_failed_home_start_reports_failure_even_when_adb_exits_zero(self):
        result, _, data, locked = self.run_command('tile-shot', fail_home=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('Could not return to Home', result.stderr)
        self.assertTrue(data)
        self.assertFalse(locked)

    def test_tile_shot_preserves_an_already_open_grid_viewport(self):
        result, log, data, locked = self.run_command('tile-shot', already_open=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotIn('amzn://apps/android?a_lib', log)
        self.assertTrue(data.startswith(b'\x89PNG\r\n\x1a\n'))
        self.assertIn('android.intent.category.HOME', log)
        self.assertFalse(locked)

    def test_capture_waits_through_unexpected_foreground_until_grid_resumes(self):
        result, log, data, locked = self.run_command('tile-shot', delayed=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertGreaterEqual(log[:log.index('screencap')].count('dumpsys activity activities'), 5)
        self.assertTrue(data)
        self.assertFalse(locked)

    def test_asleep_display_is_woken_before_capture(self):
        result, log, data, locked = self.run_command('tile-shot', asleep=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertLess(log.index('KEYCODE_WAKEUP'), log.index('am start'))
        self.assertTrue(data)
        self.assertFalse(locked)

    def test_successful_start_without_grid_times_out_without_capture(self):
        result, log, data, locked = self.run_command('tile-shot', stuck=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn('Timed out waiting for Apps grid', result.stderr)
        self.assertNotIn('screencap', log)
        self.assertIn('android.intent.category.HOME', log)
        self.assertFalse(data)
        self.assertFalse(locked)

    def test_busy_tv_is_left_alone(self):
        for command in ('apps', 'tile-shot'):
            with self.subTest(command=command):
                result, log, _, _ = self.run_command(command, busy=True)
                self.assertEqual(result.returncode, 3)
                self.assertNotIn('am start', log)


if __name__ == '__main__':
    unittest.main()
