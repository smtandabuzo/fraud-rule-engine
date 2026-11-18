package com.fraudengine.domain.service;

import com.fraudengine.api.dto.request.RuleConfigUpdateRequest;
import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.persistence.entity.ProposalStatus;
import com.fraudengine.persistence.entity.SystemChangeProposalEntity;
import com.fraudengine.persistence.repository.SystemChangeProposalRepository;
import com.fraudengine.security.CurrentActorContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SystemChangeProposalServiceTest {

    @Mock
    SystemChangeProposalRepository proposalRepository;
    @Mock
    RuleConfigService ruleConfigService;
    @Mock
    SystemAuditEventService auditEventService;
    @Mock
    CurrentActorContext actorContext;
    @InjectMocks
    SystemChangeProposalService service;

    private final RuleConfigResponse currentConfig = new RuleConfigResponse(
            "AMOUNT_THRESHOLD", 50, true, Map.of("threshold", "50000"), Instant.parse("2026-11-10T12:00:00Z"));

    @Test
    void proposeCreatesPendingProposalAndAuditWithoutChangingRuleConfig() {
        when(actorContext.currentActor()).thenReturn(
                new CurrentActorContext.Actor("proposer", List.of("SSO_Editor"), "corr-1"));
        when(ruleConfigService.findByRuleNameForUpdate("AMOUNT_THRESHOLD")).thenReturn(Optional.of(currentConfig));
        when(proposalRepository.save(any())).thenAnswer(invocation -> {
            SystemChangeProposalEntity proposal = invocation.getArgument(0);
            ReflectionTestUtils.setField(proposal, "id", UUID.randomUUID());
            ReflectionTestUtils.setField(proposal, "createdAt", Instant.now());
            ReflectionTestUtils.setField(proposal, "updatedAt", Instant.now());
            return proposal;
        });

        var result = service.propose("AMOUNT_THRESHOLD",
                new RuleConfigUpdateRequest(60, false, Map.of("threshold", "70000")));

        assertThat(result.status()).isEqualTo(ProposalStatus.PENDING);
        assertThat(result.weight()).isEqualTo(60);
        assertThat(result.proposerId()).isEqualTo("proposer");
        verify(ruleConfigService, never()).update(any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyBoolean(), any());
        verify(auditEventService).record(eq("RULE_PROPOSED"), any(), anyMap(), anyMap());
    }

    @Test
    void invalidAtmParameterCannotBecomePendingProposal() {
        when(ruleConfigService.findByRuleNameForUpdate("AMOUNT_THRESHOLD"))
                .thenReturn(Optional.of(currentConfig));

        assertThatThrownBy(() -> service.propose("AMOUNT_THRESHOLD",
                new RuleConfigUpdateRequest(60, true, Map.of("threshold", "not-a-number"))))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("Invalid ATM fraud rule parameters");

        verify(proposalRepository, never()).save(any());
        verify(ruleConfigService, never()).update(any(), anyInt(), anyBoolean(), any());
        verifyNoInteractions(auditEventService);
    }

    @Test
    void legacyInvalidAtmProposalCannotBeApproved() {
        UUID id = UUID.randomUUID();
        var invalid = new SystemChangeProposalEntity(
                "AMOUNT_THRESHOLD",
                new CurrentActorContext.Actor("proposer", List.of("SSO_Editor"), "corr-1"),
                60, true, Map.of("threshold", "bad"));
        ReflectionTestUtils.setField(invalid, "id", id);
        when(actorContext.currentActor()).thenReturn(
                new CurrentActorContext.Actor("approver", List.of("SSO_RiskManager"), "corr-2"));
        when(proposalRepository.findByIdForUpdate(id)).thenReturn(Optional.of(invalid));
        when(ruleConfigService.findByRuleNameForUpdate("AMOUNT_THRESHOLD"))
                .thenReturn(Optional.of(currentConfig));

        assertThatThrownBy(() -> service.approve(id))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("Invalid ATM fraud rule parameters");

        assertThat(invalid.getStatus()).isEqualTo(ProposalStatus.PENDING);
        verify(ruleConfigService, never()).update(any(), anyInt(), anyBoolean(), any());
        verifyNoInteractions(auditEventService);
    }

    @Test
    void approveAppliesPendingChangeAndRecordsTransition() {
        UUID id = UUID.randomUUID();
        SystemChangeProposalEntity proposal = proposal(id);
        when(actorContext.currentActor()).thenReturn(
                new CurrentActorContext.Actor("approver", List.of("SSO_RiskManager"), "corr-2"));
        when(proposalRepository.findByIdForUpdate(id)).thenReturn(Optional.of(proposal));
        when(ruleConfigService.findByRuleNameForUpdate("AMOUNT_THRESHOLD")).thenReturn(Optional.of(currentConfig));
        RuleConfigResponse updated = new RuleConfigResponse(
                "AMOUNT_THRESHOLD", 60, false, Map.of("threshold", "70000"), Instant.now());
        when(ruleConfigService.update("AMOUNT_THRESHOLD", 60, false, Map.of("threshold", "70000")))
                .thenReturn(updated);
        when(proposalRepository.save(proposal)).thenReturn(proposal);

        var result = service.approve(id);

        assertThat(result.status()).isEqualTo(ProposalStatus.APPROVED);
        assertThat(result.approverId()).isEqualTo("approver");
        verify(ruleConfigService).update("AMOUNT_THRESHOLD", 60, false, Map.of("threshold", "70000"));
        verify(auditEventService).record(
                eq("RULE_APPROVED"),
                eq(id.toString()),
                argThat(before -> "PENDING".equals(before.get("status")) && before.containsKey("ruleConfig")),
                argThat(after -> "APPROVED".equals(after.get("status"))
                        && "approver".equals(after.get("approverId"))
                        && after.containsKey("ruleConfig")));
    }

    @Test
    void approveRejectsProposerSelfApprovalWithoutApplyingChange() {
        UUID id = UUID.randomUUID();
        when(actorContext.currentActor()).thenReturn(
                new CurrentActorContext.Actor("proposer", List.of("SSO_Editor"), "corr-1"));
        when(proposalRepository.findByIdForUpdate(id)).thenReturn(Optional.of(proposal(id)));

        assertThatThrownBy(() -> service.approve(id))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("own rule change");

        verify(ruleConfigService, never()).update(any(), org.mockito.ArgumentMatchers.anyInt(),
                org.mockito.ArgumentMatchers.anyBoolean(), any());
        verify(auditEventService, never()).record(any(), any(), anyMap(), anyMap());
    }

    @Test
    void staleAtmProposalCannotOverwriteNewlyApprovedConfig() {
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        var first = proposal(firstId);
        var second = proposal(secondId);
        var changed = new RuleConfigResponse("AMOUNT_THRESHOLD", 60, true,
                Map.of("threshold", "70000"), Instant.parse("2026-11-10T12:02:00Z"));
        when(actorContext.currentActor()).thenReturn(
                new CurrentActorContext.Actor("approver", List.of("SSO_RiskManager"), "corr-3"));
        when(proposalRepository.findByIdForUpdate(secondId)).thenReturn(Optional.of(second));
        when(proposalRepository.findByIdForUpdate(firstId)).thenReturn(Optional.of(first));
        when(ruleConfigService.findByRuleNameForUpdate("AMOUNT_THRESHOLD"))
                .thenReturn(Optional.of(currentConfig), Optional.of(changed));
        when(ruleConfigService.update("AMOUNT_THRESHOLD", 60, false, Map.of("threshold", "70000")))
                .thenReturn(new RuleConfigResponse("AMOUNT_THRESHOLD", 60, false,
                        Map.of("threshold", "70000"), Instant.parse("2026-11-10T12:02:00Z")));

        assertThat(service.approve(secondId).status()).isEqualTo(ProposalStatus.APPROVED);

        assertThatThrownBy(() -> service.approve(firstId))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("configuration changed");

        assertThat(first.getStatus()).isEqualTo(ProposalStatus.PENDING);
        verify(ruleConfigService, times(1)).update(anyString(), anyInt(), anyBoolean(), any());
        verify(auditEventService, times(1)).record(
                eq("RULE_APPROVED"), anyString(), anyMap(), anyMap());
    }

    @Test
    void legacyAtmProposalWithoutCapturedBaselineIsRejectedEvenIfValuesMatch() {
        UUID id = UUID.randomUUID();
        var legacy = new SystemChangeProposalEntity("AMOUNT_THRESHOLD",
                new CurrentActorContext.Actor("proposer", List.of("SSO_Editor"), "corr-1"),
                60, true, Map.of("threshold", "70000"));
        ReflectionTestUtils.setField(legacy, "id", id);
        when(actorContext.currentActor()).thenReturn(
                new CurrentActorContext.Actor("approver", List.of("SSO_RiskManager"), "corr-2"));
        when(proposalRepository.findByIdForUpdate(id)).thenReturn(Optional.of(legacy));
        when(ruleConfigService.findByRuleNameForUpdate("AMOUNT_THRESHOLD"))
                .thenReturn(Optional.of(currentConfig));

        assertThatThrownBy(() -> service.approve(id))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("configuration changed");
        assertThat(legacy.getStatus()).isEqualTo(ProposalStatus.PENDING);
        verify(ruleConfigService, never()).update(any(), anyInt(), anyBoolean(), any());
        verifyNoInteractions(auditEventService);
    }

    @Test
    void capturedBaselineIsStableForParameterOrderAndChangesForRevisions() {
        var reordered = new RuleConfigResponse("TIME_OF_DAY", 20, true,
                Map.of("start-hour", "0", "end-hour", "5"), currentConfig.updatedAt());
        var ordered = new RuleConfigResponse("TIME_OF_DAY", 20, true,
                Map.of("end-hour", "5", "start-hour", "0"), currentConfig.updatedAt());
        assertThat(AtmRuleConfigBaseline.capture(reordered))
                .isEqualTo(AtmRuleConfigBaseline.capture(ordered));
        assertThat(AtmRuleConfigBaseline.capture(reordered))
                .isNotEqualTo(AtmRuleConfigBaseline.capture(
                        new RuleConfigResponse("TIME_OF_DAY", 20, true,
                                Map.of("start-hour", "0", "end-hour", "5"),
                                currentConfig.updatedAt().plusSeconds(1))));
    }

    @Test
    void rejectTransitionsProposalAndRecordsAuditEvent() {
        UUID id = UUID.randomUUID();
        SystemChangeProposalEntity proposal = proposal(id);
        when(actorContext.currentActor()).thenReturn(
                new CurrentActorContext.Actor("reviewer", List.of("SSO_RiskManager"), "corr-3"));
        when(proposalRepository.findByIdForUpdate(id)).thenReturn(Optional.of(proposal));
        when(proposalRepository.save(proposal)).thenReturn(proposal);

        var result = service.reject(id, "Threshold requires further review");

        assertThat(result.status()).isEqualTo(ProposalStatus.REJECTED);
        assertThat(result.rejectionReason()).isEqualTo("Threshold requires further review");
        verify(auditEventService).record(
                eq("RULE_REJECTED"),
                eq(id.toString()),
                argThat(before -> "PENDING".equals(before.get("status"))
                        && !before.containsKey("approverId")),
                argThat(after -> "REJECTED".equals(after.get("status"))
                        && "reviewer".equals(after.get("approverId"))
                        && "Threshold requires further review".equals(after.get("reason"))));
    }

    @Test
    void listsAllOrFilteredProposals() {
        when(proposalRepository.findAllByOrderByCreatedAtDesc(any()))
                .thenReturn(new PageImpl<>(List.of()));
        when(proposalRepository.findAllByStatusOrderByCreatedAtDesc(eq(ProposalStatus.PENDING), any()))
                .thenReturn(new PageImpl<>(List.of()));

        assertThat(service.findProposals(0, 10, null).getContent()).isEmpty();
        assertThat(service.findProposals(0, 10, ProposalStatus.PENDING).getContent()).isEmpty();

        verify(proposalRepository).findAllByOrderByCreatedAtDesc(any());
        verify(proposalRepository).findAllByStatusOrderByCreatedAtDesc(eq(ProposalStatus.PENDING), any());
    }

    private SystemChangeProposalEntity proposal(UUID id) {
        SystemChangeProposalEntity proposal = new SystemChangeProposalEntity(
                "AMOUNT_THRESHOLD", new CurrentActorContext.Actor("proposer", List.of("SSO_Editor"), "corr-1"),
                60, false, Map.of("threshold", "70000"));
        proposal.recordAtmConfigBaseline(AtmRuleConfigBaseline.capture(currentConfig));
        ReflectionTestUtils.setField(proposal, "id", id);
        ReflectionTestUtils.setField(proposal, "createdAt", Instant.now());
        ReflectionTestUtils.setField(proposal, "updatedAt", Instant.now());
        return proposal;
    }
}
