package com.fraudengine.domain.service;

import com.fraudengine.persistence.entity.SystemAuditEventEntity;
import com.fraudengine.persistence.repository.SystemAuditEventRepository;
import com.fraudengine.security.CurrentActorContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SystemAuditQueryServiceTest {

    @Mock
    SystemAuditEventRepository repository;
    @Mock
    CurrentActorContext actorContext;
    @InjectMocks
    SystemAuditQueryService service;

    @Test
    void returnsMostRecentAuditEventsAsReadOnlyPage() {
        Instant occurredAt = Instant.parse("2026-11-10T12:00:00Z");
        SystemAuditEventEntity event = SystemAuditEventEntity.create(
                new CurrentActorContext.Actor("auditor", List.of("AUDITOR"), "corr-1"),
                "RULE_PROPOSED", "proposal-1", Map.of("weight", 10), Map.of("weight", 20));
        ReflectionTestUtils.setField(event, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(event, "occurredAt", occurredAt);
        when(repository.findAllByOrderByOccurredAtDesc(any()))
                .thenReturn(new PageImpl<>(List.of(event), PageRequest.of(0, 10), 1));

        var result = service.findEvents(0, 10);

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().getFirst().actionType()).isEqualTo("RULE_PROPOSED");
        assertThat(result.getContent().getFirst().beforeState()).containsEntry("weight", 10);
        assertThat(result.getContent().getFirst().occurredAt()).isEqualTo(occurredAt);
        verify(actorContext).requireAnyRole("AUDITOR", "RISK_MANAGER", "ADMIN");
    }
}
