package io.github.kangweizhu.backupcallingfixer;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure decision logic for the "Wi-Fi calling is not supported in this area" failure.
 *
 * That dialer message is Android's WFC_SERVICE_NOT_AVAILABLE_IN_THIS_LOCATION disconnect
 * cause, which the telephony stack produces when the carrier's IMS core answers an
 * outgoing call with SIP 403 "service not allowed in this location". Registration can
 * look perfectly healthy while this happens, so the checks here deliberately look past
 * "IMS registered": Wi-Fi Calling and its roaming half must both be on, the carrier
 * config must allow Wi-Fi Calling at all, and a SIM camped on a foreign network
 * (serving MCC different from its home MCC) is exactly the situation carriers reject
 * by location when roaming Wi-Fi Calling is off or when they geoblock the exit IP.
 */
final class WfcDiagnosis {

    enum Problem {
        WFC_OFF,
        WFC_ROAMING_OFF,
        CARRIER_WFC_UNAVAILABLE,
        /** Registered, but camped abroad: a location rejection is still possible. */
        CAMPED_ABROAD
    }

    private WfcDiagnosis() {
    }

    /**
     * @param wfcKnown        whether the Wi-Fi Calling setting could be read at all
     * @param wfcEnabled      user's Wi-Fi Calling setting
     * @param wfcRoamingKnown whether the roaming Wi-Fi Calling setting could be read
     * @param wfcRoamingEnabled user's roaming Wi-Fi Calling setting
     * @param carrierWfcKnown whether carrier config could be read
     * @param carrierWfcAvailable carrier config allows Wi-Fi Calling
     * @param homeMcc         MCC of the SIM's home network, may be null
     * @param servingOperator MCC+MNC of the network the SIM is camped on, may be null/empty
     * @param networkRoaming  whether the SIM reports roaming
     */
    static List<Problem> diagnose(boolean wfcKnown, boolean wfcEnabled,
                                  boolean wfcRoamingKnown, boolean wfcRoamingEnabled,
                                  boolean carrierWfcKnown, boolean carrierWfcAvailable,
                                  String homeMcc, String servingOperator,
                                  boolean networkRoaming) {
        List<Problem> problems = new ArrayList<>();
        if (carrierWfcKnown && !carrierWfcAvailable) {
            problems.add(Problem.CARRIER_WFC_UNAVAILABLE);
        }
        if (wfcKnown && !wfcEnabled) {
            problems.add(Problem.WFC_OFF);
        }
        if (wfcRoamingKnown && !wfcRoamingEnabled) {
            problems.add(Problem.WFC_ROAMING_OFF);
        }
        if (isCampedAbroad(homeMcc, servingOperator, networkRoaming)) {
            problems.add(Problem.CAMPED_ABROAD);
        }
        return problems;
    }

    static boolean isCampedAbroad(String homeMcc, String servingOperator,
                                  boolean networkRoaming) {
        if (networkRoaming) return true;
        if (homeMcc == null || homeMcc.isEmpty()
                || servingOperator == null || servingOperator.length() < 3) {
            return false;
        }
        return !servingOperator.startsWith(homeMcc);
    }
}
