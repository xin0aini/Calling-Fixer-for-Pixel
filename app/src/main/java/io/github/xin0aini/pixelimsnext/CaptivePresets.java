package io.github.xin0aini.pixelimsnext;

/**
 * Captive-portal (network validation) server presets.
 * Feature idea from 4plashy-disprized/pixel-ims-apn-tuner v1.2.3 (MIT);
 * implemented independently here, no upstream code copied.
 * "default" clears the override so Android uses its built-in endpoints.
 */
final class CaptivePresets {
    static final String[] IDS = {
            "default", "google_cn", "google", "cloudflare", "grapheneos",
            "xiaomi", "huawei", "vivo", "samsung_cn"
    };
    static final String[] NAMES = {
            "Default", "Google CN", "Google", "Cloudflare", "GrapheneOS",
            "Xiaomi", "Huawei", "vivo", "Samsung CN"
    };
    /** Host serving /generate_204; null for default. */
    static final String[] HOSTS = {
            null, "www.google.cn", "connectivitycheck.gstatic.com",
            "cp.cloudflare.com", "connectivitycheck.grapheneos.network",
            "connect.rom.miui.com", "connectivitycheck.platform.hicloud.com",
            "wifi.vivo.com.cn", "connectivity.samsung.com.cn"
    };

    private CaptivePresets() {
    }

    static int indexOf(String id) {
        for (int i = 0; i < IDS.length; i++) {
            if (IDS[i].equals(id)) return i;
        }
        return 0;
    }

    static String idForHost(String url) {
        if (url == null) return "default";
        for (int i = 1; i < HOSTS.length; i++) {
            if (url.contains(HOSTS[i])) return IDS[i];
        }
        return "default";
    }
}
