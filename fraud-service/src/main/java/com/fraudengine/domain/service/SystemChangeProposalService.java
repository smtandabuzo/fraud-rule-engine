package com.fraudengine.domain.service;

import com.fraudengine.api.dto.request.RuleConfigUpdateRequest;
import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.api.dto.response.SystemChangeProposalResponse;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.persistence.entity.ProposalStatus;
import com.fraudengine.persistence.entity.SystemChangeProposalEntity;
import com.fraudengine.persistence.repository.SystemChangeProposalRepository;
import com.fraudengine.security.CurrentActorContext;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SystemChangeProposalService {

    private final SystemChangeProposalRepository proposalRepository;
    private final RuleConfigService ruleConfigService;
    private final SystemAuditEventService auditEventService;
    private final CurrentActorContext actorContext;

    @Transactional
    public SystemChangeProposalResponse propose(String ruleName, RuleConfigUpdateRequest request) {
        actorContext.requireAnyRole("RISK_MANAGER", "ADMIN");
        // Lock the authoritative configuration row while capturing the ATM
        // baseline; a cached snapshot is not safe for approval concurrency.
        RuleConfigResponse current = (AtmRuleConfigBaseline.applies(ruleName)
                ? ruleConfigService.findByRuleNameForUpdate(ruleName)
                : ruleConfigService.findByRuleName(ruleName))
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "No config found for rule: " + ruleName));
        AtmRuleParameterValidator.validate(ruleName, request.parameters());
        CurrentActorContext.Actor actor = actorContext.currentActor();
        SystemChangeProposalEntity proposal = new SystemChangeProposalEntity(
                ruleName, actor, request.weight(), request.enabled(), request.parameters());
        if (AtmRuleConfigBaseline.applies(ruleName)) {
            proposal.recordAtmConfigBaseline(AtmRuleConfigBaseline.capture(current));
        }
        proposal = proposalRepository.save(proposal);

        auditEventService.record("RULE_PROPOSED", proposal.getId().toString(),
                ruleState(current), proposalState(proposal, "PENDING"));
        return toResponse(proposal);
    }

    @Transactional(readOnly = true)
    public Page<SystemChangeProposalResponse> findProposals(int page, int size, ProposalStatus status) {
        actorContext.requireAnyRole("RISK_MANAGER", "ADMIN");
        PageRequest request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<SystemChangeProposalEntity> proposals = status == null
                ? proposalRepository.findAllByOrderByCreatedAtDesc(request)
                : proposalRepository.findAllByStatusOrderByCreatedAtDesc(status, request);
        return proposals.map(this::toResponse);
    }

    @Transactional
    public SystemChangeProposalResponse approve(UUID proposalId) {
        actorContext.requireAnyRole("RISK_MANAGER", "ADMIN");
        CurrentActorContext.Actor actor = actorContext.currentActor();
        SystemChangeProposalEntity proposal = findForUpdate(proposalId);
        if (proposal.getProposerId().equals(actor.id())) {
            throw new AccessDeniedException("A proposer cannot approve their own rule change");
        }

        RuleConfigResponse current = (AtmRuleConfigBaseline.applies(proposal.getRuleName())
                ? ruleConfigService.findByRuleNameForUpdate(proposal.getRuleName())
                : ruleConfigService.findByRuleName(proposal.getRuleName()))
                .orElseThrow(() -> new EvaluationNotFoundException(
                        "Rule config not found: " + proposal.getRuleName()));
        // Revalidate persisted proposals at approval time. Malformed legacy
        // proposals must never become an effective ATM policy.
        AtmRuleParameterValidator.validate(proposal.getRuleName(), proposal.getParameters());
        if (AtmRuleConfigBaseline.applies(proposal.getRuleName())) {
            String baseline = proposal.getAtmConfigBaseline();
            if (baseline == null || !baseline.equals(AtmRuleConfigBaseline.capture(current))) {
                // A concurrent/earlier approval changed the rule since this
                // proposal was created. Legacy ATM proposals have no baseline.
                // Leave PENDING; caller must reject and resubmit after refresh.
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "ATM rule configuration changed; reject and resubmit proposal");
            }
        }
        Map<String, Object> beforeState = transitionState(proposal, "PENDING", current);
        proposal.approve(actor.id());
        RuleConfigResponse updated = ruleConfigService.update(
                proposal.getRuleName(), proposal.getWeight(), proposal.isEnabled(), proposal.getParameters());
        proposalRepository.save(proposal);
        auditEventService.record("RULE_APPROVED", proposal.getId().toString(),
                beforeState, transitionState(proposal, "APPROVED", updated));
        return toResponse(proposal);
    }

    @Transactional
    public SystemChangeProposalResponse reject(UUID proposalId, String reason) {
        actorContext.requireAnyRole("RISK_MANAGER", "ADMIN");
        CurrentActorContext.Actor actor = actorContext.currentActor();
        SystemChangeProposalEntity proposal = findForUpdate(proposalId);
        Map<String, Object> beforeState = proposalState(proposal, "PENDING");
        proposal.reject(actor.id(), reason);
        proposalRepository.save(proposal);
        auditEventService.record("RULE_REJECTED", proposal.getId().toString(),
                beforeState, proposalState(proposal, "REJECTED"));
        return toResponse(proposal);
    }

    private SystemChangeProposalEntity findForUpdate(UUID proposalId) {
        return proposalRepository.findByIdForUpdate(proposalId)
                .orElseThrow(() -> new EvaluationNotFoundException("Proposal not found: " + proposalId));
    }

    private Map<String, Object> ruleState(RuleConfigResponse config) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("ruleName", config.ruleName());
        state.put("weight", config.weight());
        state.put("enabled", config.enabled());
        state.put("parameters", config.parameters());
        return state;
    }

    private Map<String, Object> proposalState(SystemChangeProposalEntity proposal, String status) {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("proposalId", proposal.getId());
        state.put("ruleName", proposal.getRuleName());
        state.put("proposerId", proposal.getProposerId());
        if (proposal.getApproverId() != null) {
            state.put("approverId", proposal.getApproverId());
        }
        state.put("weight", proposal.getWeight());
        state.put("enabled", proposal.isEnabled());
        state.put("parameters", proposal.getParameters());
        state.put("status", status);
        if ("REJECTED".equals(status) && proposal.getRejectionReason() != null) {
            state.put("reason", proposal.getRejectionReason());
        }
        return state;
    }

    private Map<String, Object> transitionState(SystemChangeProposalEntity proposal, String status,
                                                RuleConfigResponse config) {
        Map<String, Object> state = proposalState(proposal, status);
        state.put("ruleConfig", ruleState(config));
        return state;
    }

    private SystemChangeProposalResponse toResponse(SystemChangeProposalEntity proposal) {
        return new SystemChangeProposalResponse(
                proposal.getId(), proposal.getRuleName(), proposal.getProposerId(),
                proposal.getProposerRoles(), proposal.getWeight(), proposal.isEnabled(),
                proposal.getParameters(), proposal.getStatus(), proposal.getApproverId(),
                proposal.getRejectionReason(), proposal.getCreatedAt(), proposal.getUpdatedAt());
    }
}
