package com.fraudengine.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fraudengine.api.dto.response.EvaluationStatsResponse;
import com.fraudengine.api.dto.response.FraudEvaluationResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.api.dto.response.RuleResultResponse;
import com.fraudengine.domain.service.FraudEvaluationService;
import com.fraudengine.domain.service.FraudRuleQueryService;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.exception.TransactionAlreadyProcessedException;
import com.fraudengine.persistence.entity.FraudEvaluationEntity;
import com.fraudengine.persistence.mapper.FraudEvaluationMapper;
import com.fraudengine.security.ApiKeyValidator;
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
import static org.mockito.ArgumentMatchers.any;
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

    private static final String VALID_KEY = "test-api-key-001";
    private static final String CLIENT_NAME = "test-client";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @MockBean ApiKeyValidator apiKeyValidator;
    @MockBean FraudEvaluationService fraudEvaluationService;
    @MockBean FraudRuleQueryService fraudRuleQueryService;
    @MockBean FraudEvaluationMapper fraudEvaluationMapper;

    private FraudEvaluationResponse sampleResponse;
    private FraudEvaluationEntity sampleEntity;

    @BeforeEach
    void setUp() {
        // Single answer handles all cases — avoids stub ordering issues with anyString()/specific combos
        doAnswer(inv -> {
            String key = inv.getArgument(0, String.class);
            return VALID_KEY.equals(key) ? Optional.of(CLIENT_NAME) : Optional.empty();
        }).when(apiKeyValidator).validate(any());

        sampleEntity = new FraudEvaluationEntity();
        sampleEntity.setId(UUID.fromString("00000000-0000-0000-0000-000000000001"));
        sampleEntity.setTransactionId("txn-001");
        sampleEntity.setCustomerId("CUST001");
        sampleEntity.setDecision("APPROVED");
        sampleEntity.setRiskScore(10);
        sampleEntity.setEvaluatedAt(Instant.now());
        sampleEntity.setRuleResults(List.of());

        sampleResponse = new FraudEvaluationResponse(
                "00000000-0000-0000-0000-000000000001",
                "txn-001", "CUST001", "APPROVED", 10, Instant.now(), List.of()
        );
    }

    // ── POST /assess ─────────────────────────────────────────────────────────

    @Test
    void assess_validKeyAndBody_returns201WithDecision() throws Exception {
        when(fraudEvaluationService.evaluate(any())).thenReturn(null);
        when(fraudEvaluationMapper.toEntity(any())).thenReturn(sampleEntity);
        when(fraudEvaluationMapper.toResponse(sampleEntity)).thenReturn(sampleResponse);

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
        when(fraudEvaluationService.findById(id)).thenReturn(sampleEntity);
        when(fraudEvaluationMapper.toResponse(sampleEntity)).thenReturn(sampleResponse);

        mockMvc.perform(get("/api/v1/evaluations/{id}", id)
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("APPROVED"));
    }

    @Test
    void findById_unknownId_returns404() throws Exception {
        UUID id = UUID.randomUUID();
        when(fraudEvaluationService.findById(id))
                .thenThrow(new EvaluationNotFoundException("Evaluation not found: " + id));

        mockMvc.perform(get("/api/v1/evaluations/{id}", id)
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void findById_invalidUuidFormat_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/evaluations/not-a-valid-uuid")
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isBadRequest());
    }

    // ── GET / (paginated list) ────────────────────────────────────────────────

    @Test
    void findAll_noFilters_returns200PagedResults() throws Exception {
        when(fraudEvaluationService.findAll(isNull(), isNull(), any(Pageable.class)))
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
                new RuleMetadataResponse("VELOCITY_CHECK", "Velocity rule", 40),
                new RuleMetadataResponse("AMOUNT_THRESHOLD", "Amount rule", 50)
        ));

        mockMvc.perform(get("/api/v1/rules")
                        .header("X-API-Key", VALID_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("VELOCITY_CHECK"));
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

    // ── helpers ───────────────────────────────────────────────────────────────

    private String validAssessBody() {
        return """
                {
                  "transactionId": "txn-001",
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
    }
}
