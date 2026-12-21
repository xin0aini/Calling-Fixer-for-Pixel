#!/usr/bin/env python3
"""Report (or pin) upstream releases for the merged feature sources.

Usage: python3 tools/sync_upstreams.py [--apply]
Reads docs/upstreams.json, queries the GitHub API for each repo's latest
release and default-branch head, and prints what changed since the pin.
With --apply, updates the pin file. It never downloads or executes upstream
code; porting changes stays a reviewed, manual step (see docs/UPSTREAMS.md).
"""
import json
import pathlib
import sys
import urllib.request

PIN = pathlib.Path(__file__).resolve().parent.parent / "docs" / "upstreams.json"


def get(url):
    req = urllib.request.Request(url, headers={"Accept": "application/vnd.github+json"})
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.load(r)


def main():
    apply = "--apply" in sys.argv
    data = json.loads(PIN.read_text())
    changed = False
    for name, info in data.items():
        repo = info["repo"]
        try:
            rel = get(f"https://api.github.com/repos/{repo}/releases/latest")
            tag = rel.get("tag_name")
        except Exception:
            tag = None
        head = get(f"https://api.github.com/repos/{repo}/commits/HEAD")["sha"][:7]
        status = "up to date"
        if tag and tag.lstrip("v") != str(info.get("pinned_release")):
            status = f"new release {tag} (pinned {info.get('pinned_release')})"
            changed = True
        elif head != info.get("pinned_commit"):
            status = f"new commits, head {head} (pinned {info.get('pinned_commit')})"
            changed = True
        print(f"{name}: {status}")
        if apply:
            if tag:
                info["pinned_release"] = tag.lstrip("v")
            info["pinned_commit"] = head
    if apply:
        PIN.write_text(json.dumps(data, indent=2) + "\n")
        print("pin file updated" if changed else "pin file refreshed")
    return 1 if changed and not apply else 0


if __name__ == "__main__":
    raise SystemExit(main())
