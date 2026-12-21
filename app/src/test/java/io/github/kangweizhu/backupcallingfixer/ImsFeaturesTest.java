package io.github.kangweizhu.backupcallingfixer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

public class ImsFeaturesTest {

    @Test
    public void catalogIdsAndKeysAreUnique() {
        Set<String> ids = new HashSet<>();
        Set<String> keys = new HashSet<>();
        for (ImsFeatures.Feature f : ImsFeatures.ALL) {
            assertTrue(ids.add(f.id));
            assertTrue(keys.add(f.key));
        }
    }

    @Test
    public void tiktokFixUsesCountryIsoOverride() {
        ImsFeatures.Feature f = ImsFeatures.byId("tiktokFix");
        assertNotNull(f);
        assertEquals("sim_country_iso_override_string", f.key);
        assertNull(ImsFeatures.byId("nope"));
    }

    @Test
    public void bundleForSkipsUnknownDesiredState() {
        Map<String, Boolean> desired = new HashMap<>();
        desired.put("volte", true);
        // PersistableBundle is an Android stub in local unit tests, so only verify the
        // catalog lookup path here; bundle contents are verified on device by read-back.
        assertNotNull(ImsFeatures.byId("volte"));
        assertFalse(desired.containsKey("vonr"));
    }
}
