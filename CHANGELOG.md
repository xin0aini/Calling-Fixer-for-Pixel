# Changelog

Versioning: releases start at **0.1.0** and bump the patch number for each
new release (0.1.1, 0.1.2, ...). Tag each release `vX.Y.Z`; the release
workflow builds the signed APK with that version name, and `versionCode` is
derived from it (0.1.0 → 100, 0.1.1 → 101) so updates install over the
previous version.

## 0.1.1 — 2026-12-21

- New launcher icon: deep-space backdrop with an aurora orbit ring,
  handset, and orbit node, as an adaptive icon with a monochrome
  (themed icon) layer. Replaces the stock Android call drawable.

## 0.1.0 — 2026-12-21

First release of Pixel IMS Next.

- Cross-SIM backup calling fix: one-tap enable of hidden Backup calling,
  iwlan exclusion from VPN by Google, IMS re-registration, with read-back
  verification.
- Wi-Fi Calling and roaming Wi-Fi Calling switches for the non-data SIM,
  plus region-rejection diagnosis (carrier allowance, serving MCC+MNC,
  roaming state).
- Per-SIM carrier IMS feature switches: VoLTE, VoWiFi, VoNR, ViLTE, UT,
  USSD over IMS, cross-SIM availability, roaming Wi-Fi Calling default,
  5G NSA/SA, NR signal bars, LTE+ icon, APN editing unlock, one-tap reset
  to carrier defaults.
- TikTok network fix for mainland-China SIMs and captive-portal
  network-validation fix.
- Shizuku four-state activation (no root), aurora-glass light/dark UI.
- Upstream attribution in README and NOTICE.md; upstream versions pinned
  in `docs/upstreams.json` with a sync script.
