package com.fraudengine.api.controller;

import com.fraudengine.api.dto.request.ApiKeyProvisionRequest;
import com.fraudengine.api.dto.response.ApiKeyMetadataResponse;
import com.fraudengine.api.dto.response.ApiKeyRotationResponse;
import com.fraudengine.domain.service.ApiKeyAdminService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Validated
@RestController
@RequestMapping("/api/v1/admin/keys")
@Tag(name = "API Key Administration", description = "Provision, rotate, and manage API keys")
public class ApiKeyAdminController {

    private final ApiKeyAdminService apiKeyAdminService;

    public ApiKeyAdminController(ApiKeyAdminService apiKeyAdminService) {
        this.apiKeyAdminService = apiKeyAdminService;
    }

    @GetMapping
    @Operation(summary = "List all API keys (metadata only — no key hashes)")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<ApiKeyMetadataResponse>> listAll() {
        return ResponseEntity.ok(apiKeyAdminService.listAll());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Provision a new API key — returns the plaintext key once")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiKeyRotationResponse> provision(@Valid @RequestBody ApiKeyProvisionRequest request) {
        ApiKeyRotationResponse response = apiKeyAdminService.provision(
                request.clientName(), request.role(), request.allowedCustomerIds());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{clientName}/rotate")
    @Operation(summary = "Rotate the API key for an existing client — old key is immediately invalidated")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiKeyRotationResponse> rotate(@PathVariable String clientName) {
        return ResponseEntity.ok(apiKeyAdminService.rotate(clientName));
    }

    @PatchMapping("/{clientName}/status")
    @Operation(summary = "Activate or deactivate an API key without deleting it")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiKeyMetadataResponse> setStatus(
            @PathVariable String clientName,
            @RequestBody @NotNull Map<String, Boolean> body) {
        boolean active = Boolean.TRUE.equals(body.get("active"));
        return ResponseEntity.ok(apiKeyAdminService.setActive(clientName, active));
    }
}
