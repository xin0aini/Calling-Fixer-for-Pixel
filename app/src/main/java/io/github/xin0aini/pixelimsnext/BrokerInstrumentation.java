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
            finish(Activity.RESULT_OK, result);
        } catch (Throwable t) {
            result.putString("ok", "false");
            result.putString("error", describe(t));
            finish(Activity.RESULT_CANCELED, result);
        }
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
                    result.putString("verified", "true");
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
                    String forbidden = findForbiddenPlmn(subId);
                    if (forbidden != null) plmn = forbidden;
                    if (plmn == null || plmn.isEmpty()) {
                        throw new IllegalStateException(
                                "no forbidden network found in scan");
                    }
                    tm.setNetworkSelectionModeManual(plmn, true);
                } else {
                    tm.setNetworkSelectionModeAutomatic();
                }
                Thread.sleep(500);
                boolean blocked = tm.getNetworkSelectionMode()
                        == android.telephony.TelephonyManager.NETWORK_SELECTION_MODE_MANUAL;
                result.putString("networkBlocked", String.valueOf(blocked));
                result.putString("manualPlmn", plmn == null ? "" : plmn);
                result.putString("verified", String.valueOf(blocked == enabled));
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
