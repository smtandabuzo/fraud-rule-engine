package com.fraudengine.api.controller;

import com.fraudengine.api.dto.response.SystemChangeProposalResponse;
import com.fraudengine.config.SecurityConfig;
import com.fraudengine.domain.service.FraudRuleQueryService;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.domain.service.SystemAuditEventService;
import com.fraudengine.domain.service.SystemAuditQueryService;
import com.fraudengine.domain.service.SystemChangeProposalService;
import com.fraudengine.persistence.entity.ProposalStatus;
import com.fraudengine.security.ApiKeyValidator;
import com.fraudengine.security.ValidatedApiKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {FraudRuleController.class, SystemChangeProposalController.class, SystemAuditEventController.class})
@Import(SecurityConfig.class)
class SystemChangeControllersTest {

    private static final String ADMIN_KEY = "admin-key";
    private static final String RISK_MANAGER_KEY = "risk-manager-key";
    private static final String AUDITOR_KEY = "auditor-key";
    private static final String ANALYST_KEY = "analyst-key";

    @Autowired
    MockMvc mockMvc;
    @MockitoBean
    ApiKeyValidator apiKeyValidator;
    @MockitoBean
    FraudRuleQueryService fraudRuleQueryService;
    @MockitoBean
    RuleConfigService ruleConfigService;
    @MockitoBean
    SystemChangeProposalService proposalService;
    @MockitoBean
    SystemAuditQueryService auditQueryService;
    @MockitoBean
    SystemAuditEventService auditEventService;

    @BeforeEach
    void setUp() {
        doAnswer(invocation -> {
            String key = invocation.getArgument(0, String.class);
            return switch (key == null ? "" : key) {
                case ADMIN_KEY -> java.util.Optional.of(new ValidatedApiKey("admin", "ADMIN", null));
                case RISK_MANAGER_KEY -> java.util.Optional.of(new ValidatedApiKey("risk", "RISK_MANAGER", null));
                case AUDITOR_KEY -> java.util.Optional.of(new ValidatedApiKey("auditor", "AUDITOR", null));
                case ANALYST_KEY -> java.util.Optional.of(new ValidatedApiKey("analyst", "FRAUD_ANALYST", null));
                default -> java.util.Optional.empty();
            };
        }).when(apiKeyValidator).validate(any());
    }

    @Test
    void listsProposalsForRiskManagers() throws Exception {
        when(proposalService.findProposals(0, 20, null)).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/proposals").header("X-API-Key", RISK_MANAGER_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void createsProposalAsPending() throws Exception {
        Instant now = Instant.now();
        SystemChangeProposalResponse proposal = new SystemChangeProposalResponse(
                UUID.randomUUID(), "AMOUNT_THRESHOLD", "actor-1", List.of("SSO_Editor"), 55, true,
                Map.of("threshold", "40000"), ProposalStatus.PENDING, null, null, now, now);
        when(proposalService.propose(eq("AMOUNT_THRESHOLD"), any())).thenReturn(proposal);

        mockMvc.perform(post("/api/v1/rules/AMOUNT_THRESHOLD/proposals")
                        .header("X-API-Key", RISK_MANAGER_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weight":55,"enabled":true,"parameters":{"threshold":"40000"}}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void approvesProposalForRiskManager() throws Exception {
        UUID id = UUID.randomUUID();
        when(proposalService.approve(id)).thenReturn(response(id, ProposalStatus.APPROVED));

        mockMvc.perform(post("/api/v1/proposals/{id}/approve", id).header("X-API-Key", RISK_MANAGER_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void rejectsProposalAndForwardsOptionalReason() throws Exception {
        UUID id = UUID.randomUUID();
        when(proposalService.reject(id, "Needs further review"))
                .thenReturn(response(id, ProposalStatus.REJECTED));

        mockMvc.perform(post("/api/v1/proposals/{id}/reject", id)
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Needs further review\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    void auditEventsAreAvailableToAuditorsButNotAnalysts() throws Exception {
        when(auditQueryService.findEvents(0, 20)).thenReturn(Page.empty());

        mockMvc.perform(get("/api/v1/audit-events").header("X-API-Key", AUDITOR_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        mockMvc.perform(get("/api/v1/audit-events").header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    @Test
    void recordsSsoActivityForRiskManagersButNotAnalysts() throws Exception {
        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", RISK_MANAGER_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"USER_SIGNED_IN\"}"))
                .andExpect(status().isNoContent());
        verify(auditEventService).recordUserActivity("USER_SIGNED_IN", null);

        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", RISK_MANAGER_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"USER_SIGNED_OUT\"}"))
                .andExpect(status().isNoContent());
        verify(auditEventService).recordUserActivity("USER_SIGNED_OUT", null);

        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", ANALYST_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"USER_SIGNED_IN\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void recordsBoundedAtmAccessAndDeniedRuleEventsForRiskManagerApiClient() throws Exception {
        String paymentId = "11111111-1111-4111-8111-111111111111";
        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", RISK_MANAGER_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"ATM_PAYMENT_DETAILS_VIEWED\",\"targetResourceId\":\"" + paymentId + "\"}"))
                .andExpect(status().isNoContent());
        verify(auditEventService).recordUserActivity("ATM_PAYMENT_DETAILS_VIEWED", paymentId);

        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", RISK_MANAGER_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"RULE_ACTION_DENIED\",\"targetResourceId\":\"RULE_PROPOSAL_CREATE\"}"))
                .andExpect(status().isNoContent());
        verify(auditEventService).recordUserActivity("RULE_ACTION_DENIED", "RULE_PROPOSAL_CREATE");

        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", ANALYST_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"RULE_ACTION_DENIED\",\"targetResourceId\":\"RULE_PROPOSAL_CREATE\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void rejectsFreeformOrSensitiveAuditTargetIdentifiers() throws Exception {
        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", RISK_MANAGER_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"ATM_PAYMENT_DETAILS_VIEWED\",\"targetResourceId\":\"PAN-123456\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsUnsupportedSsoActivityTypes() throws Exception {
        mockMvc.perform(post("/api/v1/audit-events/activity")
                        .header("X-API-Key", RISK_MANAGER_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"actionType\":\"DASHBOARD_VIEWED\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void proposalActionsAreRestrictedToApprovers() throws Exception {
        mockMvc.perform(post("/api/v1/proposals/{id}/approve", UUID.randomUUID())
                        .header("X-API-Key", AUDITOR_KEY))
                .andExpect(status().isForbidden());
    }

    private SystemChangeProposalResponse response(UUID id, ProposalStatus status) {
        Instant now = Instant.now();
        return new SystemChangeProposalResponse(id, "AMOUNT_THRESHOLD", "actor-1", List.of("SSO_Editor"),
                55, true, Map.of(), status, "reviewer", null, now, now);
    }
}
