"""Run a check with retained output, live forwarding and quiet-period feedback."""
import codecs
import os
import subprocess
import time


def run_logged(command, log_path, *, cwd, label, wait_on_interrupt=False,
               quiet_seconds=30):
    # Regular files work with Windows child processes too, without pipe reader threads.
    environment = dict(os.environ, PYTHONUNBUFFERED='1', CELASTRINA_PROGRESS_PARENT='1')
    heartbeat = os.environ.get('CELASTRINA_PROGRESS_PARENT') != '1'
    started = last_output = time.monotonic()
    decoder = codecs.getincrementaldecoder('utf-8')(errors='replace')
    with log_path.open('wb') as log, log_path.open('rb') as reader:
        log.write((' '.join(command) + '\n').encode('utf-8'))
        log.flush()
        child = subprocess.Popen(command, cwd=cwd, env=environment, stdout=log, stderr=subprocess.STDOUT)
        interrupted = False
        try:
            while True:
                try:
                    data = reader.read(65536)
                    finished = child.poll() is not None
                    if not data and finished:
                        data = reader.read(65536)
                    now = time.monotonic()
                    if data:
                        print(decoder.decode(data), end='', flush=True)
                        last_output = now
                    elif finished:
                        print(decoder.decode(b'', final=True), end='', flush=True)
                        return child.returncode
                    elif heartbeat and now - last_output >= quiet_seconds:
                        seconds = int(now - started)
                        print(f'{label} still running — elapsed {seconds // 60}m {seconds % 60:02d}s', flush=True)
                        last_output = now
                    if not data:
                        time.sleep(.1)
                except KeyboardInterrupt:
                    if wait_on_interrupt:
                        continue
                    interrupted = True
                    raise
        finally:
            # Retain ownership until the child exits, including the host runner's lock.
            # The caller can then record an interrupted result without leaving a child behind.
            while child.poll() is None:
                try:
                    child.wait()
                except KeyboardInterrupt:
                    interrupted = True
            if interrupted and not wait_on_interrupt:
                raise KeyboardInterrupt
