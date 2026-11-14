package com.fraudengine.authorization;

/**
 * Simulated authorization response. DE39 is an application-defined illustrative code.
 * No issuer or card-network authorization is implied.
 */
public record IsoAuthorizationResponse(
        String mti, String stan, String retrievalReferenceNumber,
        String terminalId, String responseCode) {

    public IsoAuthorizationResponse {
        if (!"0110".equals(mti)) {
            throw new IllegalArgumentException("Response MTI must be 0110");
        }
        if (stan == null || !stan.matches("[0-9]{6}")
                || retrievalReferenceNumber == null || !retrievalReferenceNumber.matches("[A-Za-z0-9]{12}")
                || terminalId == null || !terminalId.matches("[A-Za-z0-9]{8}")
                || responseCode == null || !responseCode.matches("[0-9]{2}")) {
            throw new IllegalArgumentException("Invalid simulated response field");
        }
    }

    public static IsoAuthorizationResponse from(IsoAuthorizationRequest request, String responseCode) {
        return new IsoAuthorizationResponse("0110", request.stan(),
                request.retrievalReferenceNumber(), request.terminalId(), responseCode);
    }
}
