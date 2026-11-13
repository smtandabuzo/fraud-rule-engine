package com.fraudengine.authorization;

import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.FraudEvaluationService;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Internal simulation adapter: uses the real fraud evaluation write path, including its
 * transactional outbox. Not a public endpoint, real issuer authorization or cash debit.
 *
 * Repeated requests currently inherit FraudEvaluationService's duplicate rejection;
 * persistent replay of a prior authorization response is not yet implemented.
 */
@Service
public class SimulatedAuthorizationWorkflow {
    private final FraudEvaluationService fraudEvaluationService;

    public SimulatedAuthorizationWorkflow(FraudEvaluationService fraudEvaluationService) {
        this.fraudEvaluationService = Objects.requireNonNull(fraudEvaluationService);
    }

    public IsoAuthorizationResponse authorize(IsoAuthorizationRequest request, SimulationContext context) {
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(context, "context");
        // Only the explicitly modelled ZAR test profile is supported at this stage.
        if (!"710".equals(request.currencyCode()) || !"ZAR".equals(context.currencyAlpha())
                || !"ZA".equals(context.countryCode())) {
            throw new IllegalArgumentException("Unsupported or inconsistent synthetic currency profile");
        }
        Transaction transaction = new Transaction(
                request.replayKey(),
                request.retrievalReferenceNumber(),
                context.syntheticCustomerId(),
                context.syntheticAccountId(),
                request.terminalId(),
                "6011",
                BigDecimal.valueOf(request.amountInMinorUnits(), 2),
                context.currencyAlpha(),
                context.countryCode(),
                null,
                context.occurredAt()
        );
        FraudEvaluation evaluation = fraudEvaluationService.evaluate(transaction);
        return SimulatedAuthorizationPolicy.decide(
                request, evaluation.decision(), context.simulatedAvailableMinorUnits());
    }

    /**
     * Explicit synthetic inputs, not account balances retrieved from a financial ledger.
     */
    public record SimulationContext(String syntheticCustomerId, String syntheticAccountId,
                                    String currencyAlpha, String countryCode,
                                    Instant occurredAt, long simulatedAvailableMinorUnits) {
        public SimulationContext {
            if (syntheticCustomerId == null || syntheticCustomerId.isBlank()
                    || syntheticAccountId == null || syntheticAccountId.isBlank()
                    || currencyAlpha == null || !currencyAlpha.matches("[A-Z]{3}")
                    || countryCode == null || !countryCode.matches("[A-Z]{2}")
                    || occurredAt == null || occurredAt.isAfter(Instant.now())
                    || simulatedAvailableMinorUnits < 0) {
                throw new IllegalArgumentException("Invalid synthetic authorization context");
            }
        }
    }
}
