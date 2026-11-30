# Verification before pushing

Install the tracked pre-push hook in each checkout with:

```sh
python3 -B scripts/install-hooks.py
```

The installer scopes Git configuration to the current worktree and refuses to replace custom hooks.
It requires Git with worktree configuration support, Python 3, JDK 17, and the Android SDK used by
this repository. Existing custom hooks can invoke `python3 -B scripts/verify-push.py --hook`, passing
Git's pre-push ref updates on stdin.

Commit the work first. The hook verifies the clean checked-out commit by running the Python script
suite and `scripts/host-check.py` (Gradle `check`). It blocks the push if either fails, the checkout is
dirty, HEAD changes during verification, or a pushed source commit differs from HEAD. Branch and tag
deletions need no source verification. Push other commits from their own checked-out worktrees.

Successful runs produce `build/push-check/<commit>/passed.json`, with the source SHA, commands and
completion time, alongside command logs. Another push of the same clean commit reuses that result.
A new commit requires new verification. To rerun after changing local tools or dependencies:

```sh
python3 -B scripts/verify-push.py --force
```

Receipts are local convenience records, not a security boundary. CI verifies the submitted source
independently. Local verification does not run device tests; Device CI supplies the API 25/34 gates.

# CI feedback

Host CI (`ci.yml`) and Device CI (`device-ci.yml`) run independently on pull requests and main pushes.
Feature branches receive CI when their PR opens or updates, avoiding duplicate push/PR runs. Each
workflow cancels superseded runs on its own ref. Both also support manual dispatch.

Host CI contains unit tests, lint, source checks, Windows checks and secret scanning. A host failure
can be rerun as soon as Host CI finishes, while emulator gates continue in Device CI. Release and
Nightly publication still run their own required checks and reusable emulator gates before publishing.
