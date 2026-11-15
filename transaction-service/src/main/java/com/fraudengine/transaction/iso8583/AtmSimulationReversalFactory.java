package com.fraudengine.transaction.iso8583;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Synthetic reversal-advice FORMAT builder only. Does not perform a reversal,
 * alter balances, or assert that a cash dispense has occurred.
 *
 * Institution identifiers are explicit trusted synthetic fixture inputs:
 * they must not be fabricated from ATM wire fields.
 */
public final class AtmSimulationReversalFactory {
    private AtmSimulationReversalFactory() {}

    public record SyntheticInstitutionIds(String acquiringId, String forwardingId) {
        public SyntheticInstitutionIds {
            if (acquiringId == null || !acquiringId.matches("[0-9]{11}")
                    || forwardingId == null || !forwardingId.matches("[0-9]{11}"))
                throw new IllegalArgumentException("Trusted synthetic institution IDs must be 11 digits");
        }
    }

    /** Deterministic correlated 0420 message for an original validated 0200. */
    public static AtmProfileCodec.Message reversalAdvice(
            AtmProfileCodec.Message original, SyntheticInstitutionIds trustedInstitutions) {
        Objects.requireNonNull(original, "original");
        Objects.requireNonNull(trustedInstitutions, "trustedInstitutions");
        if (!"0200".equals(original.mti()))
            throw new IllegalArgumentException("Original ATM message must be 0200");
        var originalFields = original.fields();
        String de90 = "0200" + originalFields.get(11) + originalFields.get(7)
                + trustedInstitutions.acquiringId() + trustedInstitutions.forwardingId();
        // The message stays a synthetic protocol fixture: no business reversal occurs here.
        Map<Integer, String> reversalFields = new HashMap<>(originalFields);
        reversalFields.remove(12);
        reversalFields.remove(13);
        reversalFields.put(90, de90);
        return new AtmProfileCodec.Message("0420", reversalFields);
    }

    /**
     * Verify the response correlates to the reversal advice before reporting
     * any protocol-level acknowledgement; do not equate an 0430/00 with
     * completed durable reversal until Spec 09 has verified that effect.
     */
    public static boolean isCorrelatedAcknowledgement(
            AtmProfileCodec.Message advice, AtmProfileCodec.Message response) {
        if (advice == null || response == null
                || !"0420".equals(advice.mti()) || !"0430".equals(response.mti()))
            return false;
        for (int field : new int[]{3, 4, 7, 11, 37, 41, 49, 90}) {
            if (!Objects.equals(advice.fields().get(field), response.fields().get(field)))
                return false;
        }
        return true;
    }
}
