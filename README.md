# Pixel IMS Next

[![Build](https://github.com/xin0aini/pixel-IMS-next/actions/workflows/build.yml/badge.svg)](https://github.com/xin0aini/pixel-IMS-next/actions/workflows/build.yml)

English | [简体中文](README.zh-CN.md)

**Pixel IMS Next** — VoLTE / VoWiFi / VoNR / Cross-SIM backup calling and carrier IMS feature switches for Google Pixel, via Shizuku, no root.

> Unofficial community project. Not affiliated with or endorsed by Google. "Pixel" is a trademark of Google LLC. See [NOTICE.md](NOTICE.md) for upstream attribution and licenses.

Make your Pixel bring up Wi-Fi Calling on one SIM using the other SIM's mobile data.

## Features

### Cross-SIM backup calling & Wi-Fi Calling fix

*Upstream: [KangweiZhu/Backup-Calling-Fixer-for-Pixel](https://github.com/KangweiZhu/Backup-Calling-Fixer-for-Pixel) (MIT) — the original implementation this project is based on.*

- **One-tap fix** — turns on the hidden Backup calling (cross-SIM calling) tied to "Switch mobile data automatically", so one SIM's Wi-Fi Calling comes up over the other SIM's mobile data without Wi-Fi.
- **VPN by Google compatibility** — keeps the Wi-Fi Calling component (iwlan) out of VPN by Google's tunnel, which Pixel otherwise lets break cross-SIM registration, then re-registers IMS without restarting the VPN.
- **Wi-Fi Calling switches** — enables Wi-Fi Calling and Wi-Fi Calling while roaming for the non-data SIM, with Wi-Fi preferred in both cases.
- **Region-rejection diagnosis** — shows IMS registration, ePDG state, whether the carrier config allows Wi-Fi Calling / cross-SIM calling, the serving network (MCC+MNC) and roaming state, so a "Wi-Fi calling is not supported in this area" rejection can be told apart from a local switch being off. Every change is read back and logged as verified or unverified.

### Carrier IMS feature switches (per SIM)

*Feature reference: [4plashy-disprized/pixel-ims-apn-tuner](https://github.com/4plashy-disprized/pixel-ims-apn-tuner) (MIT) and [ryfineZ/carrier-ims-for-pixel](https://github.com/ryfineZ/carrier-ims-for-pixel) (Apache License 2.0). No upstream source code is copied; the switches are reimplemented against public Android CarrierConfig keys.*

Each SIM gets its own CarrierConfig switches, written as one desired-state override and read back for verification:

- **Calling:** VoLTE, VoWiFi (Wi-Fi Calling), VoNR (voice over 5G NR), ViLTE (video over LTE)
- **Supplementary services:** UT (supplementary services over IMS), USSD over IMS
- **Cross-SIM & roaming:** carrier cross-SIM IMS availability, carrier default for Wi-Fi Calling while roaming
- **5G & display:** 5G NSA/SA availability, 5G NR signal bars, LTE+ / 4G data icon
- **APN:** unlock adding / editing APNs
- **Reset:** one tap clears the overrides and restores carrier defaults

> CarrierConfig overrides replace rather than merge, so don't write them from this app and another CarrierConfig tool at the same time — the last writer wins. A switch being on also doesn't guarantee the carrier offers the service; availability still depends on your carrier, plan and device.

### Network fixes

*Feature reference: [ryfineZ/carrier-ims-for-pixel](https://github.com/ryfineZ/carrier-ims-for-pixel) (Apache License 2.0); reimplemented from scratch, no Apache-2.0 code copied.*

- **TikTok network fix** — for mainland-China SIMs, overrides the SIM country ISO that apps read from CarrierConfig (`sim_country_iso_override_string`). It does not change the modem MCC/MNC or your location.
- **Network validation fix** — fixes "connected, no internet" captive-portal checks by pointing Android's connectivity validation at a reachable endpoint, with read-back verification.

### Activation & interface

- **Shizuku activation, no root** — a persistent status card walks through every state: Shizuku not installed (jump to install), not running (open Shizuku), not authorized (request permission), and ready. Returning to the app refreshes the state and reconnects automatically.
- **Aurora-glass UI** — light and dark themes with an aurora-gradient status banner, glass-style cards, and touch targets of at least 48dp. Design references: [ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) and [apple-design-skill](https://github.com/dickwu/apple-design-skill) (both MIT, design guidance only, no code included).
- **Upstream tracking** — upstream versions are pinned in `docs/upstreams.json` with a sync script (`tools/sync_upstreams.py`) that only queries the GitHub API, so new upstream features can be ported into the feature catalog (`ImsFeatures.java`) without restructuring the app. See `docs/ARCHITECTURE.md` and `docs/UPSTREAMS.md`.

## The problem

A common dual-SIM setup:

- **SIM1** has a cellular data plan.
- **SIM2** has no data plan, or roaming is off.

On most phones, as long as SIM1's mobile data is on, the phone brings up SIM2's Wi-Fi Calling over SIM1's data, even when SIM2 isn't roaming and there is no Wi-Fi. SIM2 can still make and receive calls and texts.

**Pixel can't do this reliably.** This comes mainly from differences between Pixel's system code and AOSP. A Pixel brings up SIM2's Wi-Fi Calling only while it's connected to Wi-Fi. Without Wi-Fi, SIM2's Wi-Fi Calling drops and SIM2 shows "Emergency calls only" or "No service": no calls in or out, no texts.

This has been a known problem for a long time:

- [Reddit: Has anyone gotten WiFi calling over cellular data?](https://www.reddit.com/r/GooglePixel/comments/1552ros/has_anyone_gotten_wifi_calling_over_cellular_data/)
- [pixel-volte-patch: Backup Calling Guide](https://github.com/kyujin-cho/pixel-volte-patch/discussions/272)

This project fixes it at the root, so your Pixel can bring up Wi-Fi Calling over mobile data until Google fixes it.

It also makes this work with **VPN by Google** turned on, which Pixel normally doesn't support because of how it handles system uids.

## What it does

Open the app and you see right away whether SIM2's Wi-Fi Calling is working. If it isn't, the app tells you why, and **Fix everything** sorts it out:

1. **Turns on the hidden Backup calling.** Recent Pixels no longer have a "Backup calling" switch. It's tied to SIM2's "Switch mobile data automatically" instead, and when that is off, Backup calling quietly stops working.
2. **Keeps the Wi-Fi Calling component out of the VPN.** VPN by Google takes over the Pixel component that handles Wi-Fi Calling (iwlan), which stops Wi-Fi Calling from coming up. VPN by Google's "Exclude selected apps" screen doesn't even list this component.
3. **Re-registers.** After the settings change, Wi-Fi Calling sometimes doesn't come back on its own. The app re-registers it for you, without restarting the VPN.

## How to use

1. Install and start [Shizuku](https://shizuku.rikka.app/). No root needed, but the app uses Shizuku to change system settings.
2. Install this app (see "Download and build" below).
3. Open the app and allow the Shizuku permission.
4. If the banner at the top is red, tap **Fix everything**. When it turns green and says "<SIM2> Wi-Fi Calling is working · Over <SIM1> mobile data (cross-SIM)", you're done.

If it stops working later, for example after swapping SIMs, re-enabling an eSIM or changing VPN settings, open the app and tap **Fix everything** or **Re-register** again.

## Requirements

- A Pixel with two active SIMs (physical + eSIM, or two eSIMs). Tested on a Pixel 9 Pro running Android 17.
- SIM2's carrier config must allow cross-SIM calling; the app shows this as "Carrier allows cross-SIM". Most US carriers with Wi-Fi Calling (such as T-Mobile and its MVNOs) allow it. If yours doesn't, enable it first with a tool such as [Pixel IMS](https://github.com/kyujin-cho/pixel-volte-patch).

## Good to know

- **Privacy:** Once the Wi-Fi Calling component skips the VPN, the other system processes that share its identity (uid 1000) skip it too. Their traffic is small, mostly time sync and GPS assistance downloads. Your apps still go through the VPN. The call itself travels in an encrypted tunnel your local carrier can't read.
- **"Switch mobile data automatically":** With this on, Android may move mobile data to SIM2 when SIM2 has a better connection. A SIM2 with no coverage or with data roaming off won't take over.
- **Using it abroad:** Your Wi-Fi Calling carrier can tell from the connection that you're abroad. Carriers like Tello and T-Mobile officially support Wi-Fi Calling abroad, so this is fine. In an emergency, call the local emergency number.

## "Wi-Fi calling is not supported in this area"

If IMS shows as registered but an outgoing call fails with "Wi-Fi calling is not supported in this area", the carrier's IMS core rejected the call by location (SIP 403 "service not allowed in this location"). Registration succeeding does not rule this out.

**Fix everything** now also turns on Wi-Fi Calling itself and Wi-Fi Calling while roaming for the non-data SIM, and prefers Wi-Fi over cellular in both cases. The roaming half matters when that SIM is camped on a foreign network: without it, calls are exactly the ones carriers reject by location. The SIM card in the app shows both switches, whether the carrier config allows Wi-Fi Calling, and the serving network (MCC+MNC) so you can see whether the SIM is camped abroad.

If it still fails after that, the remaining causes are on the carrier side and no local setting can override them: the carrier geoblocks Wi-Fi Calling by the exit IP iwlan uses (note iwlan bypasses VPN by Google, so it exits via the data SIM's carrier), or the carrier bans Wi-Fi Calling in the country you are in. Check your carrier's Wi-Fi Calling country rules and emergency-address (E911) registration.

## Download and build

Download the latest APK from [Releases](https://github.com/xin0aini/pixel-IMS-next/releases/latest). Every release is signed with the same key, so new versions install over old ones.

Test builds of every push to `main` are under [Actions](https://github.com/xin0aini/pixel-IMS-next/actions/workflows/build.yml) → Artifacts (sign-in required). They use a different signature, so uninstall the release version before installing one.

Or build it yourself:

```sh
git clone https://github.com/xin0aini/pixel-IMS-next.git
cd pixel-IMS-next
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

You need JDK 17+ and the Android SDK (platform 36).

<details>
<summary>Technical details (for the curious)</summary>

**Why Pixel can't bring it up:**

1. **The Backup calling switch is tied to another setting.** Recent Settings (`CrossSimCallingViewModel`) keeps `cross_sim_calling_enabled` equal to the non-data SIM's `MOBILE_DATA_POLICY_AUTO_DATA_SWITCH`. When "Switch mobile data automatically" is off, it keeps writing 0. Carrier-config tools only change `carrier_cross_sim_ims_available_bool` (whether the carrier allows it), not this user setting.
2. **The VPN takes over iwlan.** `com.google.android.iwlan` runs as uid 1000. When a VPN covers uid 1000, Pixel's iwlan network service follows the VPN network, can't read the data SIM from it, decides data isn't on the other SIM, and skips cross-SIM registration. AOSP's iwlan uses `registerSystemDefaultNetworkCallback`, which ignores VPNs; Pixel's build differs.
3. **It doesn't recover by itself after excluding.** If uid 1000 is excluded while the VPN stays up, iwlan's network callback stays on the VPN network until Backup calling is toggled off and on (which makes iwlan re-register the callback) or the VPN reconnects.

**What the app does:**

It runs a Shizuku user service as the shell uid (which holds `MODIFY_PHONE_STATE`) and calls hidden system APIs:

- `ITelephony.setMobileDataPolicyEnabled` / `setCrossSimCallingEnabled` to turn on "Switch mobile data automatically" and Backup calling;
- `ITelephony.getImsRegTechnologyForMmTel` and `dumpsys` to read IMS registration and iwlan / ePDG state;
- `IVpnManager.getAppExclusionList` / `setAppExclusionList` to append iwlan to VPN by Google's exclusion list without touching other entries.

"Write carrier app list" is an advanced option. It sends Settings the broadcast VPN by Google uses to report carrier apps (`UPDATE_CARRIER_APP_LIST`) and **replaces** that list.

</details>

## Disclaimer

Not affiliated with or endorsed by Google. Pixel is a trademark of Google LLC. The app relies on hidden system APIs that can change in any update. Use at your own risk.

## License

[MIT](LICENSE)

## Screenshot

<img src="docs/backup-calling-fullscreen.png" width="320" alt="Control center: Wi-Fi not connected, SIM2 showing Backup Calling">

Wi-Fi isn't connected ("Networks available"), and the status bar shows SIM2's *Backup Calling* (scrolling text) running over SIM1's 5G.

## Upstream & attribution

- [KangweiZhu/Backup-Calling-Fixer-for-Pixel](https://github.com/KangweiZhu/Backup-Calling-Fixer-for-Pixel) (MIT, © Kangwei Zhu) — original cross-SIM / iwlan VPN-exclusion implementation this project is based on; original copyright retained in [LICENSE](LICENSE).
- [4plashy-disprized/pixel-ims-apn-tuner](https://github.com/4plashy-disprized/pixel-ims-apn-tuner) (MIT) — IMS feature-matrix reference; no source code copied, catalog reimplemented against public Android CarrierConfig keys.
- [ryfineZ/carrier-ims-for-pixel](https://github.com/ryfineZ/carrier-ims-for-pixel) (Apache License 2.0) — TikTok / captive-portal fix feature reference; no Apache-2.0 code copied, reimplemented from scratch.
- UI design references: [ui-ux-pro-max-skill](https://github.com/nextlevelbuilder/ui-ux-pro-max-skill) and [apple-design-skill](https://github.com/dickwu/apple-design-skill) (both MIT) — design guidance only, no code included.

Full details in [NOTICE.md](NOTICE.md); upstream sync process in [docs/UPSTREAMS.md](docs/UPSTREAMS.md).
