# Upstream tracking & sync

Pinned upstream state lives in `docs/upstreams.json`. Check for updates with:

```bash
python3 tools/sync_upstreams.py          # report only
python3 tools/sync_upstreams.py --apply  # update the pin file after review
```

Sync workflow when an upstream release appears:

1. Read the upstream changelog/release notes.
2. Port feature changes into `ImsFeatures.java` (catalog) and strings; keep
   privileged writes in `PrivService` with read-back verification.
3. For tuner carrier-database/APN changes, update the vendored data module
   (planned) from the upstream release asset and record its version in
   `docs/upstreams.json`; do not hand-edit generated carrier data.
4. Run unit tests + compile checks, then open a PR referencing the upstream
   release. The weekly repository watch already reports new upstream versions.
