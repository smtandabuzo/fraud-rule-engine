package com.fraudengine.domain.service;

import com.fraudengine.persistence.entity.SystemAuditEventEntity;
import com.fraudengine.persistence.repository.SystemAuditEventRepository;
import com.fraudengine.security.CurrentActorContext;
import org.hibernate.annotations.Immutable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SystemAuditEventServiceTest {

    @Mock
    SystemAuditEventRepository repository;
    @Mock
    CurrentActorContext actorContext;
    @InjectMocks
    SystemAuditEventService service;

    @Test
    void recordPersistsImmutableActorAndStateSnapshot() {
        when(actorContext.currentActor()).thenReturn(new CurrentActorContext.Actor(
                "risk-user", List.of("SSO_RiskManager"), "correlation-1"));
        Map<String, Object> ruleConfig = new HashMap<>(Map.of("threshold", "700"));

        service.record("RULE_PROPOSED", "proposal-1",
                Map.of("ruleConfig", ruleConfig), Map.of("weight", 20));

        ArgumentCaptor<SystemAuditEventEntity> captor = ArgumentCaptor.forClass(SystemAuditEventEntity.class);
        verify(repository).save(captor.capture());
        SystemAuditEventEntity event = captor.getValue();
        assertThat(event.getActorId()).isEqualTo("risk-user");
        assertThat(event.getActorRoles()).containsExactly("SSO_RiskManager");
        assertThat(event.getBeforeState()).containsEntry("ruleConfig", Map.of("threshold", "700"));
        assertThat(event.getAfterState()).containsEntry("weight", 20);
        ruleConfig.put("threshold", "900");
        assertThat(event.getBeforeState()).containsEntry("ruleConfig", Map.of("threshold", "700"));
        assertThatThrownBy(() -> ((Map<?, ?>) event.getBeforeState().get("ruleConfig")).clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThat(event.getCorrelationId()).isEqualTo("correlation-1");
        assertThat(SystemAuditEventEntity.class).hasAnnotation(Immutable.class);
        assertThat(Arrays.stream(SystemAuditEventRepository.class.getMethods())
                .map(java.lang.reflect.Method::getName))
                .doesNotContain("delete", "deleteAll", "deleteById");
    }

    @Test
    void recordUserActivityPersistsActorAndRoleSnapshot() {
        when(actorContext.currentActor()).thenReturn(new CurrentActorContext.Actor(
                "sso-user", List.of("SSO_Admin"), "correlation-2"));

        service.recordUserActivity("USER_SIGNED_IN");

        ArgumentCaptor<SystemAuditEventEntity> captor = ArgumentCaptor.forClass(SystemAuditEventEntity.class);
        verify(repository).save(captor.capture());
        SystemAuditEventEntity event = captor.getValue();
        assertThat(event.getActionType()).isEqualTo("USER_SIGNED_IN");
        assertThat(event.getActorId()).isEqualTo("sso-user");
        assertThat(event.getTargetResourceId()).isEqualTo("sso-user");
        assertThat(event.getActorRoles()).containsExactly("SSO_Admin");
        assertThat(event.getBeforeState()).isEmpty();
        assertThat(event.getAfterState()).containsEntry("roles", List.of("SSO_Admin"));
        assertThat(event.getCorrelationId()).isEqualTo("correlation-2");
    }

    @Test
    void recordUserActivityRejectsUnsupportedTypes() {
        assertThatThrownBy(() -> service.recordUserActivity("DASHBOARD_VIEWED"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recordAtmDetailAccessPersistsOnlyPaymentUuidAndSignedActorIdentity() {
        when(actorContext.currentActor()).thenReturn(new CurrentActorContext.Actor(
                "oidc-operator", List.of("SSO_Auditor"), "trace-activity-1"));
        String paymentId = "11111111-1111-4111-8111-111111111111";
        service.recordUserActivity("ATM_PAYMENT_DETAILS_VIEWED", paymentId);

        ArgumentCaptor<SystemAuditEventEntity> captor =
                ArgumentCaptor.forClass(SystemAuditEventEntity.class);
        verify(repository).save(captor.capture());
        var event = captor.getValue();
        assertThat(event.getActionType()).isEqualTo("ATM_PAYMENT_DETAILS_VIEWED");
        assertThat(event.getTargetResourceId()).isEqualTo(paymentId);
        assertThat(event.getActorId()).isEqualTo("oidc-operator");
        assertThat(event.getActorRoles()).containsExactly("SSO_Auditor");
        assertThat(event.getBeforeState()).isEmpty();
        assertThat(event.getAfterState()).containsOnlyKeys("roles");
        assertThat(event.getCorrelationId()).isEqualTo("trace-activity-1");
    }

    @Test
    void recordSecurityDenialPersistsAllowlistedActionNotClientPayload() {
        when(actorContext.currentActor()).thenReturn(new CurrentActorContext.Actor(
                "editor-oidc", List.of("SSO_Editor"), "trace-activity-2"));
        service.recordUserActivity("RULE_ACTION_DENIED", "RULE_PROPOSAL_CREATE");
        ArgumentCaptor<SystemAuditEventEntity> captor =
                ArgumentCaptor.forClass(SystemAuditEventEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getActionType()).isEqualTo("RULE_ACTION_DENIED");
        assertThat(captor.getValue().getTargetResourceId()).isEqualTo("RULE_PROPOSAL_CREATE");
        assertThat(captor.getValue().getActorId()).isEqualTo("editor-oidc");
        assertThat(captor.getValue().getAfterState()).containsOnlyKeys("roles");
    }

    @Test
    void rejectUntrustedActivityTargets() {
        assertThatThrownBy(() -> service.recordUserActivity(
                "ATM_PAYMENT_DETAILS_VIEWED", "PAN:1234")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recordUserActivity(
                "RULE_ACTION_DENIED", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recordUserActivity(
                "RULE_ACTION_DENIED", "/api/v1/rules?secret=abc"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.recordUserActivity(
                "USER_SIGNED_IN", "another-actor"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void recordUserActivityAcceptsSignOutEvents() {
        when(actorContext.currentActor()).thenReturn(new CurrentActorContext.Actor(
                "sso-user", List.of("SSO_Admin"), "correlation-3"));

        service.recordUserActivity("USER_SIGNED_OUT");

        ArgumentCaptor<SystemAuditEventEntity> captor = ArgumentCaptor.forClass(SystemAuditEventEntity.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getActionType()).isEqualTo("USER_SIGNED_OUT");
    }
}
