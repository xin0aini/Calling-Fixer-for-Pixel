package io.github.kangweizhu.backupcallingfixer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class WfcDiagnosisTest {

    @Test
    public void everythingOnAtHomeHasNoProblems() {
        List<WfcDiagnosis.Problem> p = WfcDiagnosis.diagnose(
                true, true, true, true, true, true, "310", "310260", false);
        assertTrue(p.isEmpty());
    }

    @Test
    public void roamingOffIsFlaggedEvenWhenRegistered() {
        // The reported failure: IMS registers over cross-SIM, outgoing calls are then
        // rejected by location because roaming Wi-Fi Calling was never turned on.
        List<WfcDiagnosis.Problem> p = WfcDiagnosis.diagnose(
                true, true, true, false, true, true, "310", "46000", true);
        assertEquals(List.of(WfcDiagnosis.Problem.WFC_ROAMING_OFF,
                WfcDiagnosis.Problem.CAMPED_ABROAD), p);
    }

    @Test
    public void carrierDisallowingWfcIsFlaggedFirst() {
        List<WfcDiagnosis.Problem> p = WfcDiagnosis.diagnose(
                true, false, true, false, true, false, "310", "310260", false);
        assertEquals(WfcDiagnosis.Problem.CARRIER_WFC_UNAVAILABLE, p.get(0));
        assertTrue(p.contains(WfcDiagnosis.Problem.WFC_OFF));
    }

    @Test
    public void unknownSettingsAreNotGuessed() {
        List<WfcDiagnosis.Problem> p = WfcDiagnosis.diagnose(
                false, false, false, false, false, false, null, null, false);
        assertTrue(p.isEmpty());
    }

    @Test
    public void campedAbroadByMccMismatch() {
        assertTrue(WfcDiagnosis.isCampedAbroad("310", "46011", false));
        assertFalse(WfcDiagnosis.isCampedAbroad("460", "46011", false));
        assertFalse(WfcDiagnosis.isCampedAbroad("310", "", false));
        assertTrue(WfcDiagnosis.isCampedAbroad(null, null, true));
    }
}
