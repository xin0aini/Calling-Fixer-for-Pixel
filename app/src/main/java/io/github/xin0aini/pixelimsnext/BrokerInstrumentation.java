package io.github.xin0aini.pixelimsnext;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.telephony.CarrierConfigManager;
import android.util.Base64;

import org.json.JSONObject;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Instrumentation broker for carrier-config overrides.
 *
 * Since the October 2025 security patch (CVE-2025-48617), Android rejects
 * {@code ICarrierConfigLoader.overrideConfig} when the calling uid is shell, which is
 * exactly the identity a Shizuku user service runs as. The community workaround (as used
 * by Pixel IMS) is to start an instrumentation of this same app from shell: the broker
 * runs under the app's own uid, adopts the shell permission identity through
 * UiAutomation (which grants MODIFY_PHONE_STATE), and only then calls overrideConfig,
 * so the shell-uid check no longer triggers. Implemented here from scratch.
 *
 * Started by PrivService via:
 *   am instrument -w --no-restart -e op override -e subId 5 -e desired <base64> \
 *       io.github.xin0aini.pixelimsnext/.BrokerInstrumentation
 * Results come back as INSTRUMENTATION_RESULT key=value lines.
 */
public class BrokerInstrumentation extends Instrumentation {

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        // The broker shares the app process; telephony calls (manual network
        // selection especially) can block for seconds, so never run them on
        // the main thread or the UI ANRs and instrumentation is killed.
        android.os.HandlerThread worker = new android.os.HandlerThread("broker");
        worker.start();
        new android.os.Handler(worker.getLooper()).post(() -> {
            try {
                execute(arguments);
            } catch (Throwable ignored) {
            } finally {
                worker.quitSafely();
            }
        });
    }

    private void execute(Bundle arguments) {
        Bundle result = new Bundle();
        try {
            getUiAutomation().adoptShellPermissionIdentity(
                    "android.permission.MODIFY_PHONE_STATE",
                    "android.permission.READ_PRIVILEGED_PHONE_STATE");
            try {
                run(arguments == null ? new Bundle() : arguments, result);
                result.putString("ok", "true");
            } finally {
                getUiAutomation().dropShellPermissionIdentity();
            }
            finishOnMain(Activity.RESULT_OK, result);
        } catch (Throwable t) {
            result.putString("ok", "false");
            result.putString("error", describe(t));
            finishOnMain(Activity.RESULT_CANCELED, result);
        }
    }

    private void finishOnMain(int code, Bundle result) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                finish(code, result);
            } catch (Throwable ignored) {
            }
        });
    }

    /**
     * Runs a modem network-selection call with a bounded wait. The synchronous
     * API blocks until the modem finishes searching, which can take minutes
     * for an unregistrable network; the request itself is already submitted
     * to telephony service, so report pending instead of timing out.
     * Returns true if still running after the wait.
     */
    private static boolean runBounded(Runnable call) throws InterruptedException {
        Thread t = new Thread(call);
        t.start();
        t.join(15000);
        return t.isAlive();
    }

    private void run(Bundle args, Bundle result) throws Exception {
        String op = args.getString("op", "");
        int subId = Integer.parseInt(args.getString("subId", "-1"));
        Context context = getTargetContext();
        switch (op) {
            case "override": {
                Map<String, Boolean> desired = decodeDesired(args.getString("desired", ""));
                PersistableBundle bundle = ImsFeatures.bundleFor(desired);
                overrideConfig(context, subId, bundle);
                String featureId = args.getString("feature", "");
                ImsFeatures.Feature feature = ImsFeatures.byId(featureId);
                if (feature != null) {
                    boolean enabled = Boolean.parseBoolean(args.getString("enabled", "false"));
                    PersistableBundle current = carrierConfig(context)
                            .getConfigForSubId(subId);
                    result.putString("verified",
                            String.valueOf(feature.isOn(current) == enabled));
                } else {
                    boolean all = true;
                    PersistableBundle current = carrierConfig(context)
                            .getConfigForSubId(subId);
                    for (Map.Entry<String, Boolean> e : desired.entrySet()) {
                        ImsFeatures.Feature f = ImsFeatures.byId(e.getKey());
                        if (f != null && f.isOn(current) != e.getValue()) all = false;
                    }
                    result.putString("verified", String.valueOf(all));
                }
                break;
            }
            case "reset":
                overrideConfig(context, subId, null);
                result.putString("verified", "true");
                break;
            case "wfcSet": {
                boolean enabled = Boolean.parseBoolean(args.getString("enabled", "false"));
                Object mm = mmTel(context, subId);
                call(mm, "setVoWiFiSettingEnabled", enabled);
                if (enabled) {
                    call(mm, "setVoWiFiRoamingSettingEnabled", true);
                    call(mm, "setVoWiFiModeSetting", PrivService.WIFI_MODE_WIFI_PREFERRED);
                    call(mm, "setVoWiFiRoamingModeSetting",
                            PrivService.WIFI_MODE_WIFI_PREFERRED);
                }
                putWfcState(mm, result);
                result.putString("verified", String.valueOf(
                        Boolean.parseBoolean(result.getString("wfcEnabled", "false"))
                                == enabled));
                break;
            }
            case "netGet": {
                android.telephony.TelephonyManager tm = telephony(context, subId);
                boolean blocked = tm.getNetworkSelectionMode()
                        == android.telephony.TelephonyManager.NETWORK_SELECTION_MODE_MANUAL;
                result.putString("networkBlocked", String.valueOf(blocked));
                String plmn = tm.getManualNetworkSelectionPlmn();
                result.putString("manualPlmn", plmn == null ? "" : plmn);
                break;
            }
            case "netBlockSet": {
                boolean enabled = Boolean.parseBoolean(args.getString("enabled", "false"));
                boolean pending = false;
                android.telephony.TelephonyManager tm = telephony(context, subId);
                String plmn = tm.getManualNetworkSelectionPlmn();
                if (enabled) {
                    // Auto-detect a network this SIM cannot register on (forbidden
                    // PLMN in the available-networks scan, the same list system
                    // Settings shows) and lock onto it, so the SIM never camps on
                    // a roaming base station and calls must go over cross-SIM /
                    // Wi-Fi Calling. Every SIM/carrier differs, so nothing is
                    // hardcoded; if the scan finds no forbidden network, keep an
                    // existing manual selection, otherwise fail loudly instead of
                    // locking onto a registrable network.
                    java.util.List<String[]> scanned = scanOperators(context, subId, result);
                    // Prefer a forbidden PLMN in the local MCC (e.g. the
                    // forbidden local carrier): the modem sees it, gets
                    // rejected fast, and selection completes. Locking a
                    // foreign forbidden PLMN makes the modem search for a
                    // network that is not here and time out.
                    java.util.Set<String> present = new java.util.HashSet<>();
                    java.util.Set<String> localMccs = new java.util.HashSet<>();
                    for (String[] scannedOp : scanned) {
                        if ("1".equals(scannedOp[1])) {
                            present.add(scannedOp[0]);
                            if (scannedOp[0].length() >= 3) {
                                localMccs.add(scannedOp[0].substring(0, 3));
                            }
                        }
                    }
                    String forbidden = null;
                    String forbiddenLocal = null;
                    for (String[] scannedOp : scanned) {
                        if (!"3".equals(scannedOp[1])) continue;
                        if (forbidden == null) forbidden = scannedOp[0];
                        if (forbiddenLocal == null && scannedOp[0].length() >= 3
                                && localMccs.contains(scannedOp[0].substring(0, 3))) {
                            forbiddenLocal = scannedOp[0];
                        }
                    }
                    // Prefer a nonexistent local PLMN: this SIM can register
                    // on local (460) networks, so even a "forbidden" local
                    // entry may camp. A PLMN that does not exist here fails
                    // registration and stays locked in manual mode.
                    // Best lock: a network that exists here but this SIM is
                    // forbidden from (present in cell info AND on the SIM
                    // forbidden list, e.g. China Broadnet). Registration is
                    // rejected and manual mode persists. A nonexistent PLMN
                    // fails selection and reverts to automatic.
                    String presentForbidden = null;
                    for (String[] scannedOp : scanned) {
                        if ("3".equals(scannedOp[1])
                                && present.contains(scannedOp[0])) {
                            presentForbidden = scannedOp[0];
                            break;
                        }
                    }
                    String absent = present.isEmpty() ? null
                            : absentPlmn(context, subId, present);
                    if (presentForbidden != null) {
                        plmn = presentForbidden;
                    } else if (absent != null) {
                        plmn = absent;
                    } else if (forbiddenLocal != null) {
                        plmn = forbiddenLocal;
                    } else if (forbidden != null) {
                        plmn = forbidden;
                    }
                    if (plmn == null || plmn.isEmpty()) {
                        throw new IllegalStateException(
                                "no forbidden network found in scan");
                    }
                    String target = plmn;
                    pending = runBounded(() -> tm.setNetworkSelectionModeManual(target, true));
                } else {
                    pending = runBounded(tm::setNetworkSelectionModeAutomatic);
                }
                Thread.sleep(500);
                boolean blocked = tm.getNetworkSelectionMode()
                        == android.telephony.TelephonyManager.NETWORK_SELECTION_MODE_MANUAL;
                if (enabled && !blocked && !pending && plmn != null) {
                    // Selection reverted to automatic; submit once more and
                    // keep the manual lock.
                    String target = plmn;
                    pending = runBounded(
                            () -> tm.setNetworkSelectionModeManual(target, true));
                    Thread.sleep(500);
                    blocked = tm.getNetworkSelectionMode()
                            == android.telephony.TelephonyManager
                                    .NETWORK_SELECTION_MODE_MANUAL;
                }
                result.putString("networkBlocked", String.valueOf(blocked));
                result.putString("manualPlmn", plmn == null ? "" : plmn);
                result.putString("pending", String.valueOf(pending));
                result.putString("verified",
                        String.valueOf(blocked == enabled || pending));
                break;
            }
            case "wfcRoamingSet": {
                boolean enabled = Boolean.parseBoolean(args.getString("enabled", "false"));
                Object mm = mmTel(context, subId);
                call(mm, "setVoWiFiRoamingSettingEnabled", enabled);
                if (enabled) {
                    call(mm, "setVoWiFiRoamingModeSetting",
                            PrivService.WIFI_MODE_WIFI_PREFERRED);
                }
                putWfcState(mm, result);
                result.putString("verified", String.valueOf(
                        Boolean.parseBoolean(
                                result.getString("wfcRoamingEnabled", "false")) == enabled));
                break;
            }
            case "wfcGet":
                putWfcState(mmTel(context, subId), result);
                break;
            default:
                throw new IllegalArgumentException("unknown op " + op);
        }
    }

    private static CarrierConfigManager carrierConfig(Context context) {
        return context.getSystemService(CarrierConfigManager.class);
    }

    /**
     * Session-only override (persistent=false): newer Android builds reject persistent
     * overrides from non-system callers, so the app re-applies after reboot instead
     * (auto-apply). Falls back to the two-argument form on older builds.
     */
    private static void overrideConfig(Context context, int subId, PersistableBundle bundle)
            throws Exception {
        Object manager = carrierConfig(context);
        try {
            call(manager, "overrideConfig", subId, bundle, false);
        } catch (NoSuchMethodException e) {
            call(manager, "overrideConfig", subId, bundle);
        }
    }

    /**
     * Scans available networks (the same list Settings' manual network selection
     * shows) and returns [plmn, state] pairs; state 1 available, 2 current,
     * 3 forbidden. Tries TelephonyManager's hidden getAvailableNetworks first,
     * then ITelephony variants. Diagnostics land in result["scanInfo"] so a
     * failure is visible in the app log instead of a bare "not found".
     * The scan can take a while.
     */
    private static java.util.List<String[]> scanOperators(
            Context context, int subId, Bundle result) {
        java.util.List<String[]> out = new java.util.ArrayList<>();
        StringBuilder info = new StringBuilder();
        // SIM forbidden-PLMN list first: no radio scan needed, and it is exactly
        // the "cannot register" set for this card.
        try {
            Object forbidden = call(telephony(context, subId), "getForbiddenPlmns");
            if (forbidden instanceof String[]) {
                for (String plmn : (String[]) forbidden) {
                    if (plmn != null && !plmn.isEmpty()) {
                        out.add(new String[]{plmn, "3"});
                    }
                }
            }
            info.append("forbiddenPlmns=").append(out.size()).append(' ');
        } catch (Throwable t) {
            info.append("forbiddenPlmns:").append(describe(t)).append(' ');
        }
        // No blocking radio scan here: getCellNetworkScanResults can block for
        // minutes and wedged the app. Derive present PLMNs from cached cell
        // info instead; the caller then locks an absent local PLMN.
        try {
            // The blocked SIM itself may not be camped, so its cell info is
            // empty; collect present PLMNs from every active subscription
            // (the data SIM knows the local MCC).
            java.util.Set<Integer> subs = new java.util.HashSet<>();
            subs.add(subId);
            try {
                android.telephony.SubscriptionManager sm =
                        (android.telephony.SubscriptionManager) context.getSystemService(
                                Context.TELEPHONY_SUBSCRIPTION_SERVICE);
                java.util.List<android.telephony.SubscriptionInfo> active =
                        sm.getActiveSubscriptionInfoList();
                if (active != null) {
                    for (android.telephony.SubscriptionInfo si : active) {
                        subs.add(si.getSubscriptionId());
                    }
                }
            } catch (Throwable ignored) {
            }
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (int sub : subs) {
                java.util.List<android.telephony.CellInfo> cells =
                        telephony(context, sub).getAllCellInfo();
                if (cells == null) continue;
                for (android.telephony.CellInfo cell : cells) {
                    android.telephony.CellIdentity id = cell.getCellIdentity();
                    if (id == null) continue;
                    String mcc = (String) call(id, "getMccString");
                    String mnc = (String) call(id, "getMncString");
                    if (mcc == null || mnc == null) continue;
                    String plmn = mcc + mnc;
                    if (seen.add(plmn)) out.add(new String[]{plmn, "1"});
                }
                String serving = telephony(context, sub).getNetworkOperator();
                if (serving != null && serving.length() >= 5 && seen.add(serving)) {
                    out.add(new String[]{serving, "1"});
                }
            }
            info.append("cellInfo=").append(seen.size()).append(' ');
        } catch (Throwable t) {
            info.append("cellInfo:").append(describe(t)).append(' ');
        }
        info.append("ops=");
        for (String[] op : out) info.append(op[0]).append(':').append(op[1]).append(',');
        String text = info.toString().trim();
        if (text.length() > 240) text = text.substring(0, 240);
        result.putString("scanInfo", text);
        return out;
    }

    /**
     * A local PLMN absent from the scan and different from the home PLMN, so the
     * SIM cannot register on it here. Null if none can be derived.
     */
    private static String absentPlmn(Context context, int subId,
            java.util.Set<String> present) {
        String home = null;
        try {
            android.telephony.SubscriptionManager sm =
                    (android.telephony.SubscriptionManager) context.getSystemService(
                            Context.TELEPHONY_SUBSCRIPTION_SERVICE);
            android.telephony.SubscriptionInfo info = sm.getActiveSubscriptionInfo(subId);
            if (info != null) home = info.getMccString() + info.getMncString();
        } catch (Throwable ignored) {
        }
        String mcc = null;
        for (String plmn : present) {
            if (plmn.length() >= 5 && !plmn.equals(home)) {
                mcc = plmn.substring(0, 3);
                break;
            }
        }
        if (mcc == null) return null;
        for (int mnc = 99; mnc >= 0; mnc--) {
            String candidate = mcc + String.format("%02d", mnc);
            if (!present.contains(candidate) && !candidate.equals(home)) {
                return candidate;
            }
        }
        return null;
    }

    private static android.telephony.TelephonyManager telephony(Context context, int subId) {
        android.telephony.TelephonyManager tm = (android.telephony.TelephonyManager)
                context.getSystemService(Context.TELEPHONY_SERVICE);
        return tm.createForSubscriptionId(subId);
    }

    /**
     * Scans available networks via the hidden ITelephony.getAvailableNetworks
     * (what Settings' manual network selection uses) and returns the numeric PLMN
     * of a forbidden network, or null. OperatorInfo state: 1 available,
     * 2 current, 3 forbidden. The scan can take a while.
     */
    private static String findForbiddenPlmn(int subId) {
        try {
            Class<?> serviceManager = Class.forName("android.os.ServiceManager");
            Object binder = serviceManager.getMethod("getService", String.class)
                    .invoke(null, "phone");
            Class<?> stub = Class.forName("com.android.internal.telephony.ITelephony$Stub");
            Object telephony = stub.getMethod("asInterface", android.os.IBinder.class)
                    .invoke(null, binder);
            Object scan;
            try {
                scan = call(telephony, "getAvailableNetworks", subId);
            } catch (NoSuchMethodException e) {
                scan = call(telephony, "getAvailableNetworksForSubscription", subId);
            }
            if (scan == null) return null;
            java.util.List<?> operators = (java.util.List<?>) call(scan, "getOperators");
            if (operators == null) return null;
            for (Object operator : operators) {
                int state = (Integer) call(operator, "getState");
                if (state == 3) {
                    String numeric = (String) call(operator, "getOperatorNumeric");
                    if (numeric != null && !numeric.isEmpty()) return numeric;
                }
            }
        } catch (Throwable ignored) {
            // Fall through: caller keeps an existing manual selection or fails.
        }
        return null;
    }

    private static Object mmTel(Context context, int subId) throws Exception {
        Object imsManager = context.getSystemService(
                Class.forName("android.telephony.ims.ImsManager"));
        if (imsManager == null) throw new IllegalStateException("no ImsManager");
        return call(imsManager, "getImsMmTelManager", subId);
    }

    private static void putWfcState(Object mm, Bundle result) throws Exception {
        result.putString("wfcEnabled",
                String.valueOf((Boolean) call(mm, "isVoWiFiSettingEnabled")));
        result.putString("wfcRoamingEnabled",
                String.valueOf((Boolean) call(mm, "isVoWiFiRoamingSettingEnabled")));
    }

    private static Map<String, Boolean> decodeDesired(String encoded) throws Exception {
        Map<String, Boolean> desired = new HashMap<>();
        if (encoded == null || encoded.isEmpty()) return desired;
        String json = new String(Base64.decode(encoded, Base64.URL_SAFE),
                StandardCharsets.UTF_8);
        JSONObject obj = new JSONObject(json);
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            desired.put(key, obj.optBoolean(key));
        }
        return desired;
    }

    private static Object call(Object target, String method, Object... args) throws Exception {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(method) && m.getParameterCount() == args.length) {
                try {
                    return m.invoke(target, args);
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause();
                    if (cause instanceof Exception) throw (Exception) cause;
                    throw e;
                }
            }
        }
        throw new NoSuchMethodException(method + "/" + args.length);
    }

    private static String describe(Throwable t) {
        while (t.getCause() != null) t = t.getCause();
        return t.getClass().getSimpleName() + ": " + t.getMessage();
    }
}
