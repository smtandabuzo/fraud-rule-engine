package com.fraudengine.api.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fraudengine.api.dto.response.ApiKeyMetadataResponse;
import com.fraudengine.api.dto.response.ApiKeyRotationResponse;
import com.fraudengine.config.SecurityConfig;
import com.fraudengine.domain.service.ApiKeyAdminService;
import com.fraudengine.exception.EvaluationNotFoundException;
import com.fraudengine.security.ApiKeyValidator;
import com.fraudengine.security.ValidatedApiKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ApiKeyAdminController.class)
@Import(SecurityConfig.class)
class ApiKeyAdminControllerTest {

    private static final String ADMIN_KEY   = "admin-test-key-001";
    private static final String ANALYST_KEY = "analyst-test-key-001";

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;

    @MockBean ApiKeyValidator apiKeyValidator;
    @MockBean ApiKeyAdminService apiKeyAdminService;

    @BeforeEach
    void setUp() {
        doAnswer(inv -> {
            String key = inv.getArgument(0, String.class);
            if (ADMIN_KEY.equals(key))   return Optional.of(new ValidatedApiKey("admin-client",   "ADMIN",         null));
            if (ANALYST_KEY.equals(key)) return Optional.of(new ValidatedApiKey("analyst-client", "FRAUD_ANALYST", null));
            return Optional.empty();
        }).when(apiKeyValidator).validate(any());
    }

    // ── GET /api/v1/admin/keys ────────────────────────────────────────────────

    @Test
    void listAll_adminKey_returns200WithMetadata() throws Exception {
        ApiKeyMetadataResponse meta = new ApiKeyMetadataResponse(
                UUID.randomUUID(), "fraud-operations", "FRAUD_ANALYST",
                true, Set.of(), Instant.now(), null);
        when(apiKeyAdminService.listAll()).thenReturn(List.of(meta));

        mockMvc.perform(get("/api/v1/admin/keys")
                        .header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].clientName").value("fraud-operations"))
                .andExpect(jsonPath("$[0].role").value("FRAUD_ANALYST"))
                .andExpect(jsonPath("$[0].active").value(true));
    }

    @Test
    void listAll_nonAdminRole_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/keys")
                        .header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    @Test
    void listAll_noApiKey_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/keys"))
                .andExpect(status().isUnauthorized());
    }

    // ── POST /api/v1/admin/keys ───────────────────────────────────────────────

    @Test
    void provision_adminKey_validBody_returns201WithNewKey() throws Exception {
        ApiKeyRotationResponse response = new ApiKeyRotationResponse(
                "new-client", "someGeneratedKey123", Instant.now());
        when(apiKeyAdminService.provision(eq("new-client"), eq("AUDITOR"), isNull()))
                .thenReturn(response);

        String body = objectMapper.writeValueAsString(
                Map.of("clientName", "new-client", "role", "AUDITOR"));

        mockMvc.perform(post("/api/v1/admin/keys")
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.clientName").value("new-client"))
                .andExpect(jsonPath("$.newKey").value("someGeneratedKey123"));
    }

    @Test
    void provision_invalidRole_returns400() throws Exception {
        String body = objectMapper.writeValueAsString(
                Map.of("clientName", "bad-client", "role", "HACKER"));

        mockMvc.perform(post("/api/v1/admin/keys")
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void provision_existingClient_returns409() throws Exception {
        when(apiKeyAdminService.provision(anyString(), anyString(), any()))
                .thenThrow(new IllegalArgumentException("Client 'existing-client' already exists — use rotate to update the key"));

        String body = objectMapper.writeValueAsString(
                Map.of("clientName", "existing-client", "role", "AUDITOR"));

        mockMvc.perform(post("/api/v1/admin/keys")
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict());
    }

    // ── POST /api/v1/admin/keys/{clientName}/rotate ───────────────────────────

    @Test
    void rotate_adminKey_existingClient_returns200WithNewKey() throws Exception {
        ApiKeyRotationResponse response = new ApiKeyRotationResponse(
                "fraud-operations", "rotatedKey456", Instant.now());
        when(apiKeyAdminService.rotate("fraud-operations")).thenReturn(response);

        mockMvc.perform(post("/api/v1/admin/keys/fraud-operations/rotate")
                        .header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientName").value("fraud-operations"))
                .andExpect(jsonPath("$.newKey").value("rotatedKey456"));
    }

    @Test
    void rotate_unknownClient_returns404() throws Exception {
        when(apiKeyAdminService.rotate("unknown"))
                .thenThrow(new EvaluationNotFoundException("API key not found for client: unknown"));

        mockMvc.perform(post("/api/v1/admin/keys/unknown/rotate")
                        .header("X-API-Key", ADMIN_KEY))
                .andExpect(status().isNotFound());
    }

    @Test
    void rotate_nonAdminRole_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/admin/keys/fraud-operations/rotate")
                        .header("X-API-Key", ANALYST_KEY))
                .andExpect(status().isForbidden());
    }

    // ── PATCH /api/v1/admin/keys/{clientName}/status ──────────────────────────

    @Test
    void setStatus_adminKey_deactivate_returns200WithActiveFalse() throws Exception {
        ApiKeyMetadataResponse meta = new ApiKeyMetadataResponse(
                UUID.randomUUID(), "fraud-operations", "FRAUD_ANALYST",
                false, Set.of(), Instant.now(), null);
        when(apiKeyAdminService.setActive("fraud-operations", false)).thenReturn(meta);

        mockMvc.perform(patch("/api/v1/admin/keys/fraud-operations/status")
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void setStatus_unknownClient_returns404() throws Exception {
        when(apiKeyAdminService.setActive(eq("ghost"), anyBoolean()))
                .thenThrow(new EvaluationNotFoundException("API key not found for client: ghost"));

        mockMvc.perform(patch("/api/v1/admin/keys/ghost/status")
                        .header("X-API-Key", ADMIN_KEY)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isNotFound());
    }
}
