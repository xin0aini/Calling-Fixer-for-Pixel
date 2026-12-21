# Notices

This project is MIT-licensed (see LICENSE). Feature ideas were merged from:

- **pixel-ims-apn-tuner** by 4plashy-disprized (MIT) — IMS/APN feature matrix
  (VoLTE/VoWiFi/VoNR/ViLTE/UT/USSD/5G). No source code was copied; the feature
  catalog in `ImsFeatures.java` is original code against public Android
  CarrierConfig keys. Its 1,822-profile carrier APN database is **not** included;
  see `docs/UPSTREAMS.md` for the sync plan.
- **carrier-ims-for-pixel** by ryfineZ (Apache License 2.0) — TikTok network-fix
  and captive-portal-fix feature ideas. No Apache-2.0 source code was copied;
  both are reimplemented from scratch in this repository. If Apache-2.0 code is
  ever vendored in the future, its license text and copyright notices must be
  retained in the vendored directory per Apache-2.0 section 4.
- **Backup-Calling-Fixer-for-Pixel** by Kangwei Zhu (MIT) — original cross-SIM /
  iwlan VPN-exclusion implementation this fork is based on.
