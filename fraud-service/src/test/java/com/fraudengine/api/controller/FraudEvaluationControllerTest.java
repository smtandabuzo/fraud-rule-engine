package com.fraudengine.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fraudengine.api.dto.response.EvaluationStatsResponse;
import com.fraudengine.api.dto.response.FraudEvaluationResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.api.dto.response.RuleResultResponse;
import com.fraudengine.domain.model.FraudEvaluation;
import com.fraudengine.domain.service.FraudEvaluationQueryService;
import com.fraudengine.domain.service.FraudEvaluationService;
import com.fraudengine.domain.service.FraudRuleQueryService;
import com.fraudengine.exception.CustomerScopeViolationException;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.mapper.FraudEvaluationMapper;
import com.fraudengine.security.ApiKeyValidator;
import com.fraudengine.security.ValidatedApiKey;
import com.fraudengine.config.SecurityConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({FraudEvaluationController.class, FraudRuleController.class})
@Import(SecurityConfig.class)
class FraudEvaluationControllerTest {

    private static final String VALID_KEY    = "test-api-key-001";
    private static final String ANALYST_KEY  = "analyst-key-001";
    private static final String AUDITOR_KEY  = "auditor-key-001";
    private static final String CLIENT_NAME  = "test-client";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @MockBean ApiKeyValidator apiKeyValidator;
    @MockBean FraudEvaluationService fraudEvaluationService;
    @MockBean FraudEvaluationQueryService fraudEvaluationQueryService;
    @MockBean FraudRuleQueryService fraudRuleQueryService;
    @MockBean FraudEvaluationMapper fraudEvaluationMapper;
    @MockBean com.fraudengine.domain.service.RuleConfigService ruleConfigService;
    @MockBean com.fraudengine.domain.service.SystemChangeProposalService systemChangeProposalService;

    private FraudEvaluationResponse sampleResponse;
    private FraudEvaluationEntity sampleEntity;
    private FraudEvaluation sampleDomain;

    @BeforeEach
    void setUp() {
        // Single answer handles all cases — avoids stub ordering issues with anyString()/specific combos
        doAnswer(inv -> {
            String key = inv.getArgument(0, String.class);
            if (VALID_KEY.equals(key))   return Optional.of(new ValidatedApiKey(CLIENT_NAME, "ADMIN", null));
            if (ANALYST_KEY.equals(key)) return Optional.of(new ValidatedApiKey("fraud-operations", "FRAUD_ANALYST", null));
            if (AUDITOR_KEY.equals(key)) return Optional.of(new ValidatedApiKey("compliance-audit", "AUDITOR", null));
            return Optional.empty();
        }).when(apiKeyValidator).validate(any());

        sampleEntity = FraudEvaluationEntity.builder()
                .id(UUID.fromString("00000000-0000-0000-0000-000000000001"))
                .transactionId("txn-001")
                .customerId("CUST001")
                .decision("APPROVED")
                .riskScore(10)
                .evaluatedAt(Instant.now())
                .build();

        sampleDomain = new FraudEvaluation(
                "00000000-0000-0000-0000-000000000001", null, List.of(), 10, null, Instant.now()
        );

        sampleResponse = new FraudEvaluationResponse(
                "00000000-0000-0000-0000-000000000001",
                "txn-001", "CUST001", "APPROVED", 10, Instant.now(), List.of()
        );
    }

    // ── POST /assess ─────────────────────────────────────────────────────────

    @Test
    void assess_validKeyAndBody_returns201WithDecision() throws Exception {
        when(fraudEvaluationService.evaluate(any())).thenReturn(sampleDomain);
        when(fraudEvaluationMapper.toResponse(sampleDomain)).thenReturn(sampleResponse);

        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAssessBody()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.decision").value("APPROVED"))
                .andExpect(jsonPath("$.transactionId").value("txn-001"));
    }

    @Test
    void assess_missingApiKey_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAssessBody()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void assess_invalidApiKey_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", "wrong-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAssessBody()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void assess_blankTransactionId_returns400() throws Exception {
        String invalidBody = """
                {
                  "transactionId": "",
                  "externalRef": "EXT-001",
                  "customerId": "CUST001",
                  "accountId": "ACC001",
                  "merchantId": "MERCH001",
                  "merchantCategory": "5411",
                  "amount": 1000.00,
                  "currency": "ZAR",
                  "countryCode": "ZA",
                  "occurredAt": "2024-01-15T10:00:00Z"
                }
                """;

        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void assess_nonNumericMerchantCategory_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assessBodyWith("merchantCategory", "ABCD")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void assess_lowercaseCurrency_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assessBodyWith("currency", "zar")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void assess_lowercaseCountryCode_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assessBodyWith("countryCode", "za")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void assess_zeroAmount_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(assessBodyWith("amount", "0.00")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void assess_malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not valid json}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void findAll_invalidDecisionParam_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/evaluations")
                        .param("decision", "UNKNOWN")
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void assess_duplicateTransaction_returns409() throws Exception {
        when(fraudEvaluationService.evaluate(any()))
                .thenThrow(new TransactionAlreadyProcessedException("txn-001"));

        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAssessBody()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    // ── GET /{evaluationId} ───────────────────────────────────────────────────

    @Test
    void findById_existingId_returns200WithEvaluation() throws Exception {
        UUID id = sampleEntity.getId();
        when(fraudEvaluationQueryService.findById(eq(id), isNull())).thenReturn(sampleEntity);
        when(fraudEvaluationMapper.toResponse(sampleEntity)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/v1/evaluations/{id}", id)
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("APPROVED"));
    }

    @Test
    void findById_unknownId_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(fraudEvaluationQueryService.findById(eq(id), isNull()))
                .thenThrow(new EvaluationNotFoundException("Evaluation not found: " + id));

        mockMvc.perform(get("/api/v1/evaluations/{id}", id)
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void findById_invalidUuidFormat_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/evaluations/not-a-valid-uuid")
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'evaluationId': expected UUID"));
    }

    // ── GET / (paginated list) ────────────────────────────────────────────────

    @Test
    void findAll_noFilters_returns200PagedResults() throws Exception {
        when(fraudEvaluationQueryService.findAll(isNull(), isNull(), any(Pageable.class), isNull()))
                .thenReturn(new PageImpl<>(List.of(sampleEntity)));
        when(fraudEvaluationMapper.toResponse(sampleEntity)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/v1/evaluations")
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));
    }

    // ── GET /stats ────────────────────────────────────────────────────────────

    @Test
    void stats_validKey_returns200WithCounts() throws Exception {
        when(fraudRuleQueryService.stats())
                .thenReturn(new EvaluationStatsResponse(100, 60, 25, 15, 42.5));

        mockMvc.perform(get("/api/v1/evaluations/stats")
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalEvaluations").value(100))
                .andExpect(jsonPath("$.approved").value(60))
                .andExpect(jsonPath("$.blocked").value(15));
    }

    // ── GET /api/v1/rules ─────────────────────────────────────────────────────

    @Test
    void activeRules_validKey_returnsRuleMetadata() throws Exception {
        when(fraudRuleQueryService.activeRules()).thenReturn(List.of(
                new RuleMetadataResponse("VELOCITY_CHECK", "Velocity rule", "Velocity Risk", 40),
                new RuleMetadataResponse("AMOUNT_THRESHOLD", "Amount rule", "Transaction & Amount Risk", 50)
        ));

        mockMvc.perform(get("/api/v1/rules")
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("VELOCITY_CHECK"));
    }

    // ── RBAC enforcement ─────────────────────────────────────────────────────

    @Test
    void assess_fraudAnalystRole_returns201() throws Exception {
        when(fraudEvaluationService.evaluate(any())).thenReturn(sampleDomain);
        when(fraudEvaluationMapper.toResponse(sampleDomain)).thenReturn(sampleResponse);

        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", ANALYST_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAssessBody()))
                .andExpect(status().isCreated());
    }

    @Test
    void assess_auditorRole_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", AUDITOR_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAssessBody()))
                .andExpect(status().isForbidden());
    }

    @Test
    void stats_fraudAnalystRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/evaluations/stats")
                        .header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    @Test
    void rules_fraudAnalystRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/rules")
                        .header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    // ── Actuator bypass ───────────────────────────────────────────────────────

    @Test
    void actuatorHealth_noKey_bypassesApiFilter() throws Exception {
        // shouldNotFilter returns true for /actuator/health → filter not applied
        // The endpoint may return 200 (actuator loaded) or 404 (not in WebMvcTest slice),
        // but never 401 (auth required) or 403 (CSRF/access denied)
        mockMvc.perform(get("/actuator/health"))
                .andExpect(result -> assertThat(result.getResponse().getStatus())
                        .as("actuator/health must not require API key authentication")
                        .isNotIn(401, 403));
    }

    // ── Customer scope enforcement ────────────────────────────────────────────

    @Test
    void findById_scopedClient_outOfScopeCustomer_returns403() throws Exception {
        UUID id = sampleEntity.getId();
        doAnswer(inv -> {
            String key = inv.getArgument(0, String.class);
            if ("scoped-key".equals(key)) return Optional.of(new ValidatedApiKey("scoped-client", "FRAUD_ANALYST", Set.of("CUST-OTHER")));
            return Optional.empty();
        }).when(apiKeyValidator).validate(any());

        when(fraudEvaluationQueryService.findById(eq(id), eq(Set.of("CUST-OTHER"))))
                .thenThrow(new CustomerScopeViolationException("CUST001"));

        mockMvc.perform(get("/api/v1/evaluations/{id}", id)
                        .header("X-API-Key", "scoped-key"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void findAll_scopedClient_outOfScopeCustomerFilter_returns403() throws Exception {
        doAnswer(inv -> {
            String key = inv.getArgument(0, String.class);
            if ("scoped-key".equals(key)) return Optional.of(new ValidatedApiKey("scoped-client", "FRAUD_ANALYST", Set.of("CUST001")));
            return Optional.empty();
        }).when(apiKeyValidator).validate(any());

        when(fraudEvaluationQueryService.findAll(isNull(), eq("CUST-OTHER"), any(Pageable.class), eq(Set.of("CUST001"))))
                .thenThrow(new CustomerScopeViolationException("CUST-OTHER"));

        mockMvc.perform(get("/api/v1/evaluations")
                        .param("customerId", "CUST-OTHER")
                        .header("X-API-Key", "scoped-key"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void stats_wrongHttpMethod_returns405WithBody() throws Exception {
        mockMvc.perform(post("/api/v1/evaluations/stats")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void assess_unexpectedException_returns500WithBody() throws Exception {
        when(fraudEvaluationService.evaluate(any()))
                .thenThrow(new RuntimeException("unexpected failure"));

        mockMvc.perform(post("/api/v1/evaluations/assess")
                        .with(csrf())
                        .header("X-API-Key", VALID_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validAssessBody()))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private String validAssessBody() {
        return assessBodyWith(null, null);
    }

    private String assessBodyWith(String overrideField, String overrideValue) {
        var fields = new java.util.LinkedHashMap<String, String>();
        fields.put("transactionId",    "txn-001");
        fields.put("externalRef",      "EXT-001");
        fields.put("customerId",       "CUST001");
        fields.put("accountId",        "ACC001");
        fields.put("merchantId",       "MERCH001");
        fields.put("merchantCategory", "5411");
        fields.put("amount",           "1000.00");
        fields.put("currency",         "ZAR");
        fields.put("countryCode",      "ZA");
        fields.put("occurredAt",       "2024-01-15T10:00:00Z");
        if (overrideField != null) {
            fields.put(overrideField, overrideValue);
        }
        StringBuilder sb = new StringBuilder("{");
        fields.forEach((k, v) -> sb.append("\"").append(k).append("\":\"").append(v).append("\","));
        sb.deleteCharAt(sb.length() - 1).append("}");
        return sb.toString();
    }
}
