# Celastrina

## Agent skills

### Issue tracker

Issues live in GitHub Issues on `MasonNight/celastrina`, managed with the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

Default vocabulary: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.

## Where to start

Read `GLOSSARY.md` for domain names and the relevant decision in `docs/adr/` before changing behavior.

| Task | Start here | Tests / constraints |
| --- | --- | --- |
| Catalogue, Lookup, Failover, Household state | `core/src/main/kotlin/dev/celastrina/core/` | `core/src/test/`; reusable fakes in `core/src/testFixtures/` |
| TV screens, playback, remote control focus | `app/src/main/` | `app/src/test/` for logic; `app/src/androidTest/` for real playback and focus |
| Extension compatibility | `core/src/main/kotlin/dev/celastrina/core/extension/` | Core Extension tests, `test-extension/`, minified release device checks; ADR-0001 |
| Agent configuration and installation | `INSTALL.md`, Core configuration, app `ConfigurationProvider` | `InstallRunbookTest`, `ConfigurationProviderTest`; ADR-0002 |
| Build, APK rules, release or device tooling | `build-logic/`, `gradle/`, `scripts/`, `.github/workflows/` | Build-logic tests and script tests; [machine setup](docs/agents/build-machine.md) |

## Verification

Run `python3 -B scripts/verify.py` from the checkout root (`python` on Windows).
It compares branch changes with `origin/main`, including staged, unstaged and untracked files.
Use `--base REF` for another base, `--plan` to inspect the selection, or `--all-host` to run all host checks.
Load the [build environment](docs/agents/build-machine.md) before checks that need Gradle.

The command retains source identity, selected checks, outcomes and logs under `build/verification/`.
Exit 0 means the selected host checks passed; read the result for outstanding device checks or manual review.
For app, Core, build and unknown changes, complete the reported [device checks](docs/agents/emulator.md)
before claiming device verification. Host checks and device runners use Gradle: run them sequentially in a checkout.

## Verifying on a device

For emulator checks or household TV access, see [On-device checks](docs/agents/emulator.md).

## Linked machines

When implementing a ticket on a linked machine, follow [Remote implementation](docs/agents/remote-implementer.md).

## Private Sources

For requests to add or verify a private Source on a development or household TV, read `~/.config/celastrina/private-sources/README.md` on the machine that holds the private Extension.
