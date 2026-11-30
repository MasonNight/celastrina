# Nightly publication

Nightly runs from main at 03:00 UTC (GitHub scheduling is best effort) or through
workflow_dispatch on main. It checks the selected commit and skips the latest
published Nightly commit. Required host checks and the existing API 25/34 release
gates must succeed before signing/publication. No TV is updated automatically.

Configure a separate GitHub environment named nightly, restricted to main.
Keep the release environment and its v* protection unchanged. Required environment
secrets: NIGHTLY_KEYSTORE_BASE64 (persistent PKCS12/JKS), NIGHTLY_KEYSTORE_PASSWORD,
NIGHTLY_KEY_ALIAS, NIGHTLY_KEY_PASSWORD and TMDB_API_KEY. Required environment
variable: NIGHTLY_CERTIFICATE_SHA256, the lowercase 64-character certificate
SHA-256 reported by scripts/verify-apk-signature.sh. Back up the key and passwords
securely; never generate a new key per CI run. Missing inputs fail before release
creation. Do not copy the stable signing key into this channel.

The nightly environment was created during #79 implementation with a main-only
branch policy. The five Nightly environment secrets and NIGHTLY_CERTIFICATE_SHA256 are now
provisioned with a dedicated persistent Nightly key. The independently verified
public certificate pin is recorded in scripts/nightly-certificate.sha256.
The maintainer requested provisioning without backups. Secret values are never
printed or committed; the stable release signing identity remains separate.

The APK is the debug variant with dev.celastrina.debug / Celastrina Nightly
identity, signed with the persistent Nightly key and v2/v3 signatures. Its name is
celastrina-nightly-<UTC-date>.<versionCode>-<12-character-commit>.apk. SHA256SUMS
is uploaded alongside it. Version codes are at least run_number*1000+run_attempt
and greater than the highest retained published Nightly code; overflow fails.
Publication is serialized for the whole workflow. A rerun after successful
publication skips the unchanged commit; a failed attempt can retry with a larger
code. Failed asset uploads leave drafts, never successful published builds;
inspect/remove those drafts deliberately before retrying the same tag.

Tags are nightly-<UTC-date>-<versionCode>-<12-character-commit>; releases are
prereleases and explicitly never latest. Stable tags/semantic versions and stable
latest discovery remain independent. Only published prereleases matching this
exact Nightly tag scheme enter retention. After both asset uploads and draft
finalization succeed, retain the highest 30 codes and delete older Nightly releases
and their tags. Retention failures fail the job but do not retract the new build.

For the Install Runbook (#80): download both assets from the selected Nightly
prerelease, run sha256sum -c SHA256SUMS in the download directory, then run
scripts/verify-apk-signature.sh <apk> and compare its output to the configured
certificate pin. Inspect package dev.celastrina.debug and the versionName/code
with aapt2 dump badging before installation. The build's verifyDebugApk gate
checks package, label, artwork, version, SDK and platform rules. A local debug
key is not compatible: do not uninstall or erase Household data implicitly.

Local policy tests use synthetic release inventories and a fake GitHub boundary;
they never publish or delete live releases. CI emulator gates cover the existing
release variant, not a two-build Nightly installation/update. That final
data-preserving update and coexistence check requires provisioned signing and
device evidence.
