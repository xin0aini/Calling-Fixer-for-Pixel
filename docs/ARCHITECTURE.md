# Architecture: merged IMS features

Goal: one app with (1) pixel-ims-apn-tuner-style IMS/APN features,
(2) carrier-ims TikTok + captive-portal fixes, (3) the original project's cross-SIM /
iwlan VPN-exclusion / Wi-Fi Calling region diagnosis — while staying able to
absorb fast upstream feature updates.

## Layers

- **Feature catalog** (`ImsFeatures.java`): every CarrierConfig-backed feature is
  one entry (id, key, type, on/off values). Porting an upstream feature change is
  normally a one-line catalog edit plus a string resource.
- **Privileged engine** (`PrivService`, Shizuku shell uid): applies the complete
  desired feature state as one persistent `overrideConfig` bundle (the API
  replaces, not merges), then reads the effective config back and reports
  `verified` in the log event. Reset clears the override entirely.
- **UI** (`MainActivity`, programmatic, zero dependencies): status banner with
  region-rejection diagnosis, per-SIM cards split into Calling / IMS features /
  status sections, a Network card (captive-portal fix), and the VPN card.
  UI only renders status JSON; it holds no feature logic.
- **Diagnosis** (`WfcDiagnosis`): unchanged pure logic + unit tests.

## What is deliberately not merged yet

- tuner's 1,822-profile carrier APN database and APN provisioner, Samsung
  User-Agent templates, and EVS parameter sets. These are data-heavy and change
  fastest upstream; they belong in a vendored data module synced from upstream
  (see UPSTREAMS.md) rather than hand-ported copies that go stale.
- Local-ADB pairing (tuner) vs Shizuku (here): kept Shizuku to avoid two
  privilege channels in one app.

## Explicit non-goals

No carrier geoblock bypass, no routing iwlan through a VPN, no location
spoofing. The TikTok switch only overrides the SIM country ISO that apps read
from CarrierConfig; it does not change modem MCC/MNC.
