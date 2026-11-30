#!/usr/bin/env python3
"""Nightly publication policy. Only GitHub release API/CLI operations touch the network."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess

TAG = re.compile(r"nightly-(\d{4}-\d{2}-\d{2})-([1-9]\d*)-([0-9a-f]{12})")


def published(releases):
    return [(r, TAG.fullmatch(r["tag_name"])) for r in releases
            if r.get("prerelease") and not r.get("draft") and TAG.fullmatch(r["tag_name"])]


def plan(releases, sha, date, run, attempt):
    builds = published(releases)
    latest = max(builds, key=lambda pair: int(pair[1][2]), default=None)
    if latest and latest[1][3] == sha[:12]:
        return None
    code = max(run * 1000 + attempt, max((int(m[2]) for _, m in builds), default=0) + 1)
    if not 0 < code <= 2100000000 or not 0 < attempt < 1000:
        raise ValueError("Nightly versionCode exhausted or invalid run attempt")
    version = f"{date}.{code}-{sha[:12]}"
    return dict(code=code, version=version, tag=f"nightly-{date}-{code}-{sha[:12]}", sha=sha)


def retention(releases):
    builds = sorted(published(releases), key=lambda pair: int(pair[1][2]), reverse=True)
    return [r["tag_name"] for r, _ in builds[30:]]


def publish(build, apk, gh):
    # Create with both assets atomically as a draft, then expose it. A failed upload
    # leaves a draft, which neither discovery nor retention regards as published.
    gh("release", "create", build["tag"], "--target", build["sha"], "--prerelease",
       "--draft", "--latest=false", "--title", f"Celastrina Nightly {build['version']}",
       "--notes", f"Commit: {build['sha']}\nAndroid versionCode: {build['code']}",
       str(apk), str(apk.parent / "SHA256SUMS"))
    gh("release", "edit", build["tag"], "--draft=false", "--prerelease", "--latest=false")
    releases = json.loads(gh("api", "--paginate", "--slurp", "repos/{owner}/{repo}/releases?per_page=100"))
    for tag in retention([r for page in releases for r in page]):
        gh("release", "delete", tag, "--cleanup-tag", "--yes")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["plan", "publish"])
    parser.add_argument("--plan", default="nightly-plan.json")
    parser.add_argument("--apk")
    args = parser.parse_args()

    def gh(*args):
        return subprocess.check_output(["gh", *args], text=True)

    if args.action == "publish":
        publish(json.loads(Path(args.plan).read_text()), Path(args.apk), gh)
        return
    pages = json.loads(gh("api", "--paginate", "--slurp", "repos/{owner}/{repo}/releases?per_page=100"))
    from datetime import datetime, timezone
    build = plan([r for p in pages for r in p], os.environ["GITHUB_SHA"],
                 datetime.now(timezone.utc).strftime("%Y-%m-%d"),
                 int(os.environ["GITHUB_RUN_NUMBER"]), int(os.environ["GITHUB_RUN_ATTEMPT"]))
    with open(os.environ["GITHUB_OUTPUT"], "a") as output:
        output.write(f"changed={str(build is not None).lower()}\n")
        if build:
            Path(args.plan).write_text(json.dumps(build))
            for key, value in build.items():
                output.write(f"{key}={value}\n")


if __name__ == "__main__":
    main()
