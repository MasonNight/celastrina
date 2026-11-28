#!/usr/bin/env python3
"""Serialize host Gradle verification within this checkout and retain its output."""
import argparse
from datetime import datetime, timezone
import os
from pathlib import Path
import signal
import subprocess
import sys
import uuid


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--build-logic', action='store_true',
                        help='run only the included build logic checks')
    args = parser.parse_args()
    root = Path(__file__).resolve().parent.parent
    reports = root / 'build' / 'host-check'
    reports.mkdir(parents=True, exist_ok=True)
    # OS locks are released on process exit; the file itself remains for future callers.
    with (reports / 'verification.lock').open('a+b') as lock:
        lock.seek(0)
        # Windows byte-range locks may extend beyond EOF. Avoid reading that range:
        # a competing process's mandatory lock would reject the read before acquisition.
        try:
            if os.name == 'nt':
                import msvcrt
                msvcrt.locking(lock.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError:
            print('Host verification already running in this checkout.', file=sys.stderr)
            return 2
        stamp = datetime.now(timezone.utc).strftime('%Y%m%dT%H%M%SZ')
        log_path = reports / (stamp + '-' + uuid.uuid4().hex[:8] + '.log')
        command = [str(root / ('gradlew.bat' if os.name == 'nt' else 'gradlew')),
                   ':build-logic:check' if args.build_logic else 'check', '--console=plain']
        print(f'Verification log: {log_path}', flush=True)
        # Defer ordinary termination until the child exits, keeping checkout ownership.
        signal.signal(signal.SIGTERM, lambda signum, frame: None)
        with log_path.open('w', encoding='utf-8') as log:
            log.write(' '.join(command) + '\n')
            log.flush()
            child = subprocess.Popen(command, cwd=root, stdout=log, stderr=subprocess.STDOUT)
            # Keep the lock until Gradle exits, including when the caller interrupts.
            while True:
                try:
                    result = child.wait()
                    break
                except KeyboardInterrupt:
                    continue
        print(log_path.read_text(encoding='utf-8', errors='replace'), end='')
        return result


if __name__ == '__main__':
    sys.exit(main())
