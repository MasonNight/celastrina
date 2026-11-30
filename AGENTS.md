# Celastrina

## Agent skills

### Issue tracker

Issues live in GitHub Issues on `MasonNight/celastrina`, managed with the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

Default vocabulary: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

Single-context: one `GLOSSARY.md` and `docs/adr/` at the repo root. See `docs/agents/domain.md`.

## Before pushing

For installing hooks, commit-bound verification receipts, or CI failures, see [Verification](docs/agents/verification.md).

## Verifying on a device

For emulator checks or household TV access, see [On-device checks](docs/agents/emulator.md).

## Linked machines

When implementing a ticket on a linked machine, follow [Remote implementation](docs/agents/remote-implementer.md).

## Private Sources

For requests to add or verify a private Source on a development or household TV, read `~/.config/celastrina/private-sources/README.md` on the machine that holds the private Extension.
