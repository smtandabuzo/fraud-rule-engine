package com.fraudengine.api.controller;

import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.api.dto.response.RuleStatsResponse;
import com.fraudengine.api.dto.response.SystemChangeProposalResponse;
import com.fraudengine.config.SecurityConfig;
import com.fraudengine.domain.service.FraudRuleQueryService;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.domain.service.SystemChangeProposalService;
import com.fraudengine.engine.FraudRuleCategory;
import com.fraudengine.persistence.entity.ProposalStatus;
import com.fraudengine.security.ApiKeyValidator;
import com.fraudengine.security.ValidatedApiKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(FraudRuleController.class)
@Import(SecurityConfig.class)
class FraudRuleControllerTest {

    private static final String ADMIN_KEY = "admin-key-001";
    private static final String RISK_MANAGER_KEY = "risk-mgr-key-001";
    private static final String ANALYST_KEY = "analyst-key-001";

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

    private RuleConfigResponse sampleConfig;

    @BeforeEach
    void setUp() {
        doAnswer(inv -> {
            String key = inv.getArgument(0, String.class);
            if (ADMIN_KEY.equals(key))
                return Optional.of(new ValidatedApiKey("admin-client", "ADMIN", null));
            if (RISK_MANAGER_KEY.equals(key))
                return Optional.of(new ValidatedApiKey("risk-client", "RISK_MANAGER", null));
            if (ANALYST_KEY.equals(key))
                return Optional.of(new ValidatedApiKey("fraud-operations", "FRAUD_ANALYST", null));
            return Optional.empty();
        }).when(apiKeyValidator).validate(any());

        sampleConfig = new RuleConfigResponse(
                "VELOCITY_CHECK", 40, true,
                Map.of("maxTransactions", "5", "windowSeconds", "60"),
                Instant.parse("2026-07-29T08:00:00Z")
        );
    }

    // ── GET /api/v1/rules ─────────────────────────────────────────────────────

    @Test
    void activeRules_adminKey_returnsRuleList() throws Exception {
        when(fraudRuleQueryService.activeRules()).thenReturn(List.of(
                new RuleMetadataResponse("VELOCITY_CHECK", "Velocity rule", "Velocity Risk", 40),
                new RuleMetadataResponse("AMOUNT_THRESHOLD", "Amount rule", "Transaction & Amount Risk", 50)
        ));

        mockMvc.perform(get("/api/v1/rules").header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("VELOCITY_CHECK"))
                .andExpect(jsonPath("$[1].maxScore").value(50));
    }

    @Test
    void stats_riskManagerKey_returnsRuleCounts() throws Exception {
        Map<String, Long> categoryCounts = Map.of(
                FraudRuleCategory.TRANSACTION_AMOUNT.label(), 1L,
                FraudRuleCategory.ACCOUNT_RISK.label(), 1L,
                FraudRuleCategory.GEOGRAPHIC_RISK.label(), 1L,
                FraudRuleCategory.MERCHANT_RISK.label(), 1L,
                FraudRuleCategory.VELOCITY_RISK.label(), 2L,
                FraudRuleCategory.TRANSACTION_INTEGRITY.label(), 1L,
                FraudRuleCategory.TEMPORAL_RISK.label(), 2L,
                FraudRuleCategory.OTHER.label(), 0L);
        Map<String, Long> activeCategoryCounts = Map.of(
                FraudRuleCategory.TRANSACTION_AMOUNT.label(), 1L,
                FraudRuleCategory.ACCOUNT_RISK.label(), 1L,
                FraudRuleCategory.GEOGRAPHIC_RISK.label(), 1L,
                FraudRuleCategory.MERCHANT_RISK.label(), 1L,
                FraudRuleCategory.VELOCITY_RISK.label(), 1L,
                FraudRuleCategory.TRANSACTION_INTEGRITY.label(), 1L,
                FraudRuleCategory.TEMPORAL_RISK.label(), 2L,
                FraudRuleCategory.OTHER.label(), 0L);
        when(fraudRuleQueryService.ruleStats()).thenReturn(
                new RuleStatsResponse(9, 8, categoryCounts, activeCategoryCounts));

        mockMvc.perform(get("/api/v1/rules/stats").header("X-API-Key", RISK_MANAGER_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalRules").value(9))
                .andExpect(jsonPath("$.activeRules").value(8))
                .andExpect(jsonPath("$.rulesByCategory['Velocity Risk']").value(2))
                .andExpect(jsonPath("$.rulesByCategory['Other']").value(0))
                .andExpect(jsonPath("$.activeRulesByCategory['Velocity Risk']").value(1))
                .andExpect(jsonPath("$.activeRulesByCategory['Other']").value(0));
    }

    @Test
    void stats_adminKey_returnsRuleCounts() throws Exception {
        Map<String, Long> zeroCategoryCounts = allZeroCategoryCounts();
        when(fraudRuleQueryService.ruleStats()).thenReturn(
                new RuleStatsResponse(0, 0, zeroCategoryCounts, zeroCategoryCounts));

        var result = mockMvc.perform(get("/api/v1/rules/stats").header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isOk());
        for (FraudRuleCategory category : FraudRuleCategory.values()) {
            String categoryPath = "['" + category.label() + "']";
            result.andExpect(jsonPath("$.rulesByCategory" + categoryPath).value(0))
                    .andExpect(jsonPath("$.activeRulesByCategory" + categoryPath).value(0));
        }
    }

    @Test
    void stats_analystRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/rules/stats").header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    @Test
    void activeRules_missingKey_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/rules"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ruleConfigs_includesDisabledRulesForChangeProposals() throws Exception {
        when(ruleConfigService.loadAll()).thenReturn(Map.of(
                "VELOCITY_CHECK", sampleConfig,
                "DISABLED_RULE", new RuleConfigResponse("DISABLED_RULE", 20, false, Map.of(), Instant.now())));

        mockMvc.perform(get("/api/v1/rules/configs").header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.DISABLED_RULE.enabled").value(false));
    }

    @Test
    void activeRules_analystRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/rules").header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    // ── GET /api/v1/rules/{ruleName}/config ────────────────────────────────────

    @Test
    void getConfig_adminKey_returnsConfig() throws Exception {
        when(ruleConfigService.findByRuleName("VELOCITY_CHECK"))
                .thenReturn(Optional.of(sampleConfig));

        mockMvc.perform(get("/api/v1/rules/VELOCITY_CHECK/config")
                        .header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ruleName").value("VELOCITY_CHECK"))
                .andExpect(jsonPath("$.weight").value(40))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.parameters.maxTransactions").value("5"));
    }

    @Test
    void getConfig_riskManagerKey_returnsConfig() throws Exception {
        when(ruleConfigService.findByRuleName("VELOCITY_CHECK"))
                .thenReturn(Optional.of(sampleConfig));

        mockMvc.perform(get("/api/v1/rules/VELOCITY_CHECK/config")
                        .header("X-API-Key", RISK_MANAGER_KEY))
                .andExpect(status().isOk());
    }

    @Test
    void getConfig_unknownRule_returns404() throws Exception {
        when(ruleConfigService.findByRuleName("UNKNOWN_RULE"))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/rules/UNKNOWN_RULE/config")
                        .header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void getConfig_missingKey_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/rules/VELOCITY_CHECK/config"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getConfig_analystRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/rules/VELOCITY_CHECK/config")
                        .header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    @Test
    void getConfig_invalidRuleNamePattern_returns400() throws Exception {
        // Path variable @Pattern requires [A-Z_]+ — lowercase triggers constraint violation
        mockMvc.perform(get("/api/v1/rules/velocity_check/config")
                        .header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isBadRequest());
    }

    // ── PUT /api/v1/rules/{ruleName}/config ────────────────────────────────────

    @Test
    void updateConfig_adminKey_createsPendingProposal() throws Exception {
        Instant now = Instant.now();
        SystemChangeProposalResponse proposal = new SystemChangeProposalResponse(
                UUID.randomUUID(), "VELOCITY_CHECK", "admin-client", List.of("ADMIN"), 55, true,
                Map.of("maxTransactions", "3"), ProposalStatus.PENDING, null, null, now, now);
        when(proposalService.propose(eq("VELOCITY_CHECK"), any())).thenReturn(proposal);

        mockMvc.perform(put("/api/v1/rules/VELOCITY_CHECK/config")
                        .with(csrf())
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weight": 55, "enabled": true, "parameters": {"maxTransactions": "3"}}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.weight").value(55))
                .andExpect(jsonPath("$.ruleName").value("VELOCITY_CHECK"))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void updateConfig_weightAboveMax_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/rules/VELOCITY_CHECK/config")
                        .with(csrf())
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weight": 150, "enabled": true, "parameters": {}}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateConfig_weightBelowMin_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/rules/VELOCITY_CHECK/config")
                        .with(csrf())
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weight": -1, "enabled": true, "parameters": {}}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateConfig_analystRole_returns403() throws Exception {
        mockMvc.perform(put("/api/v1/rules/VELOCITY_CHECK/config")
                        .with(csrf())
                        .header("X-API-Key", ANALYST_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weight": 40, "enabled": true, "parameters": {}}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateConfig_unknownRule_returns404() throws Exception {
        when(proposalService.propose(eq("UNKNOWN_RULE"), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "No config found for rule: UNKNOWN_RULE"));

        mockMvc.perform(put("/api/v1/rules/UNKNOWN_RULE/config")
                        .with(csrf())
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"weight": 40, "enabled": true, "parameters": {}}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("No config found for rule: UNKNOWN_RULE"));
    }

    private static Map<String, Long> allZeroCategoryCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (FraudRuleCategory category : FraudRuleCategory.values()) {
            counts.put(category.label(), 0L);
        }
        return counts;
    }
}
