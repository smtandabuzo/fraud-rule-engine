package com.fraudengine.authorization;

import com.fraudengine.domain.model.FraudDecision;
import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.FraudEvaluationService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SimulatedAuthorizationWorkflowTest {
    private final FraudEvaluationService service = mock(FraudEvaluationService.class);
    private final SimulatedAuthorizationWorkflow workflow = new SimulatedAuthorizationWorkflow(service);
    private final IsoAuthorizationRequest request = new IsoAuthorizationRequest(
            "0100", "010000", "000000012500", "123456", "ABC123456789", "ATM00001", "710");

    @Test
    void delegatesToExistingFraudEvaluationAndPreservesCorrelation() {
        when(service.evaluate(any(Transaction.class))).thenAnswer(invocation -> {
            Transaction transaction = invocation.getArgument(0);
            assertThat(transaction.transactionId()).isEqualTo(request.replayKey());
            assertThat(transaction.amount()).isEqualByComparingTo("125.00");
            assertThat(transaction.currency()).isEqualTo("ZAR");
            return new FraudEvaluation("evaluation-1", transaction, List.of(), 10,
                    new FraudDecision.Approved(10, "low risk"), Instant.now());
        });
        var result = workflow.authorize(request,
                new SimulatedAuthorizationWorkflow.SimulationContext(
                        "synthetic-customer", "synthetic-account", "ZAR", "ZA", Instant.now(), 12500));
        assertThat(result.responseCode()).isEqualTo("00");
        assertThat(result.stan()).isEqualTo("123456");
        verify(service).evaluate(any(Transaction.class));
    }

    @Test
    void propagatesFraudEvaluationFailureWithoutIssuingApproval() {
        when(service.evaluate(any(Transaction.class))).thenThrow(new IllegalStateException("fraud unavailable"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> workflow.authorize(request,
                new SimulatedAuthorizationWorkflow.SimulationContext(
                        "synthetic-customer", "synthetic-account", "ZAR", "ZA", Instant.now(), 12500)))
                .isInstanceOf(IllegalStateException.class);
    }
}
