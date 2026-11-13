package com.fraudengine.authorization;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DurableSimulatedAuthorizationServiceTest {
    private final SimulatedAuthorizationWorkflow workflow = mock(SimulatedAuthorizationWorkflow.class);
    private final AuthorizationReplayRepository repository = mock(AuthorizationReplayRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final DurableSimulatedAuthorizationService service =
            new DurableSimulatedAuthorizationService(workflow, repository, jdbc);
    private final IsoAuthorizationRequest request = new IsoAuthorizationRequest(
            "0100", "010000", "000000012500", "123456", "ABC123456789", "ATM00001", "710");
    private final SimulatedAuthorizationWorkflow.SimulationContext context =
            new SimulatedAuthorizationWorkflow.SimulationContext(
                    "synthetic-customer", "synthetic-account", "ZAR", "ZA",
                    Instant.parse("2026-11-13T00:00:00Z"), 20000);

    private void allowAdvisoryLock() {
        when(jdbc.execute(any(ConnectionCallback.class))).thenAnswer(invocation -> {
            ConnectionCallback<?> callback = invocation.getArgument(0);
            Connection connection = mock(Connection.class);
            PreparedStatement statement = mock(PreparedStatement.class);
            when(connection.prepareStatement("SELECT pg_advisory_xact_lock(?)")).thenReturn(statement);
            callback.doInConnection(connection);
            verify(statement).setLong(eq(1), anyLong());
            verify(statement).execute();
            return null;
        });
    }

    @Test
    void firstRequestEvaluatesFraudAndStoresResponseSnapshot() {
        allowAdvisoryLock();
        when(repository.findById(request.replayKey())).thenReturn(Optional.empty());
        when(workflow.authorize(request, context)).thenReturn(IsoAuthorizationResponse.from(request, "00"));
        assertThat(service.authorize(request, context).responseCode()).isEqualTo("00");
        verify(workflow).authorize(request, context);
        verify(repository).saveAndFlush(any(AuthorizationReplayEntity.class));
    }

    @Test
    void identicalReplayReturnsCommittedResponseWithoutReevaluatingFraud() {
        allowAdvisoryLock();
        when(repository.findById(request.replayKey())).thenReturn(Optional.of(snapshot("51")));
        assertThat(service.authorize(request, context).responseCode()).isEqualTo("51");
        verifyNoInteractions(workflow);
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void alteredContextWithSameKeyIsRejectedBeforeFraudEvaluation() {
        allowAdvisoryLock();
        when(repository.findById(request.replayKey())).thenReturn(Optional.of(snapshot("00")));
        var changed = new SimulatedAuthorizationWorkflow.SimulationContext(
                "synthetic-customer", "synthetic-account", "ZAR", "ZA",
                context.occurredAt(), 500);
        assertThatThrownBy(() -> service.authorize(request, changed))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(workflow);
    }

    private AuthorizationReplayEntity snapshot(String code) {
        return new AuthorizationReplayEntity(request.replayKey(),
                AuthorizationReplayIdentity.fingerprint(request),
                DurableSimulatedAuthorizationService.fingerprintContext(context),
                code, Instant.parse("2026-11-13T00:00:00Z"));
    }
}
