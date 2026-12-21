package io.github.xin0aini.pixelimsnext;

import android.os.PersistableBundle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Catalog of CarrierConfig-backed IMS/network features merged from the feature sets of
 * pixel-ims-apn-tuner (MIT) and carrier-ims-for-pixel (Apache-2.0, TikTok fix idea only;
 * see NOTICE.md). This is original code written against public Android CarrierConfig keys,
 * kept in one file so upstream feature changes can be ported by editing this catalog alone.
 *
 * Each feature maps to one CarrierConfig key. {@link #apply} writes the complete desired
 * state as a single override bundle because CarrierConfigManager.overrideConfig replaces
 * the previous override instead of merging into it.
 */
public final class ImsFeatures {

    public enum Kind { BOOL, INT, INT_ARRAY, STRING }

    public static final class Feature {
        public final String id;
        public final String key;
        public final Kind kind;
        /** Value written when enabled (Boolean/Integer/int[]/String). */
        public final Object onValue;
        /** Value written when explicitly disabled; null means omit the key. */
        public final Object offValue;

        Feature(String id, String key, Kind kind, Object onValue, Object offValue) {
            this.id = id;
            this.key = key;
            this.kind = kind;
            this.onValue = onValue;
            this.offValue = offValue;
        }

        /** Whether an effective-config bundle currently reads as enabled. */
        public boolean isOn(PersistableBundle b) {
            if (b == null || !b.containsKey(key)) return false;
            switch (kind) {
                case BOOL:
                    return b.getBoolean(key) == (Boolean) onValue;
                case INT:
                    return b.getInt(key) == (Integer) onValue;
                case INT_ARRAY:
                    int[] v = b.getIntArray(key);
                    return v != null && v.length > 0;
                case STRING:
                    String s = b.getString(key);
                    return s != null && !s.isEmpty();
                default:
                    return false;
            }
        }

        void put(PersistableBundle b, boolean enabled) {
            Object v = enabled ? onValue : offValue;
            if (v == null) return;
            switch (kind) {
                case BOOL: b.putBoolean(key, (Boolean) v); break;
                case INT: b.putInt(key, (Integer) v); break;
                case INT_ARRAY: b.putIntArray(key, ((int[]) v).clone()); break;
                case STRING: b.putString(key, (String) v); break;
            }
        }
    }

    private static Feature bool(String id, String key) {
        return new Feature(id, key, Kind.BOOL, true, false);
    }

    public static final List<Feature> ALL;
    static {
        List<Feature> f = new ArrayList<>();
        // IMS calling features (tuner / carrier-ims feature matrix).
        f.add(bool("volte", "carrier_volte_available_bool"));
        f.add(bool("vowifi", "carrier_wfc_ims_available_bool"));
        f.add(bool("vonr", "vonr_enabled_bool"));
        f.add(bool("vilte", "carrier_vt_available_bool"));
        f.add(bool("ut", "carrier_supports_ss_over_ut_bool"));
        f.add(bool("crossSimCarrier", "carrier_cross_sim_ims_available_bool"));
        f.add(bool("wfcRoamingCarrier", "carrier_default_wfc_ims_roaming_enabled_bool"));
        f.add(new Feature("ussdIms", "carrier_ussd_method_int", Kind.INT, 1, 0));
        // 5G / display features.
        f.add(new Feature("nrSa", "carrier_nr_availabilities_int_array",
                Kind.INT_ARRAY, new int[]{1, 2}, new int[]{1}));
        f.add(bool("nrSignalBars", "show_5g_nr_signal_bars_bool"));
        f.add(bool("ltePlus", "show_4g_for_lte_data_icon_bool"));
        f.add(bool("apnEdit", "allow_adding_apns_bool"));
        // TikTok network fix for mainland-China SIMs: override the SIM country ISO that
        // apps read from CarrierConfig. Idea from carrier-ims-for-pixel (Apache-2.0);
        // implemented here from scratch. This does not change modem MCC/MNC or location.
        f.add(new Feature("tiktokFix", "sim_country_iso_override_string",
                Kind.STRING, "tw", null));
        ALL = Collections.unmodifiableList(f);
    }

    public static Feature byId(String id) {
        for (Feature f : ALL) if (f.id.equals(id)) return f;
        return null;
    }

    /** Builds the full override bundle for a desired-state map (feature id -> enabled). */
    public static PersistableBundle bundleFor(Map<String, Boolean> desired) {
        return bundleFor(desired, "tw");
    }

    /** TikTok fix country ISO is user-selectable; default Taiwan. */
    public static PersistableBundle bundleFor(Map<String, Boolean> desired, String tiktokCountry) {
        PersistableBundle b = new PersistableBundle();
        for (Feature f : ALL) {
            Boolean on = desired.get(f.id);
            if (on == null) continue;
            if (f.id.equals("tiktokFix") && on) {
                b.putString(f.key, tiktokCountry == null || tiktokCountry.isEmpty()
                        ? "tw" : tiktokCountry);
            } else {
                f.put(b, on);
            }
        }
        return b;
    }

    /** Comma-separated ids of features currently on, for the status line / diagnostics. */
    public static String effectiveSummary(PersistableBundle b) {
        StringBuilder sb = new StringBuilder();
        for (Feature f : ALL) {
            if (f.isOn(b)) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(f.id);
            }
        }
        return sb.toString();
    }

    private ImsFeatures() {
    }
}
