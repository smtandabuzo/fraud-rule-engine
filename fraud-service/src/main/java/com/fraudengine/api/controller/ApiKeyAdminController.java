package com.fraudengine.api.controller;

import com.fraudengine.api.dto.request.ApiKeyProvisionRequest;
import com.fraudengine.api.dto.request.SetActiveRequest;
import com.fraudengine.api.dto.response.ApiKeyMetadataResponse;
import com.fraudengine.api.dto.response.ApiKeyRotationResponse;
import com.fraudengine.domain.service.ApiKeyAdminService;
import com.fraudengine.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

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
    @ApiResponses({
        @ApiResponse(responseCode = "200"),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Insufficient role — ADMIN required",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<List<ApiKeyMetadataResponse>> listAll() {
        return ResponseEntity.ok(apiKeyAdminService.listAll());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Provision a new API key — returns the plaintext key once")
    @ApiResponses({
        @ApiResponse(responseCode = "201"),
        @ApiResponse(responseCode = "400", description = "Validation error — invalid role or field constraint",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Insufficient role — ADMIN required",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "409", description = "Client name already exists",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiKeyRotationResponse> provision(@Valid @RequestBody ApiKeyProvisionRequest request) {
        ApiKeyRotationResponse response = apiKeyAdminService.provision(
                request.clientName(), request.role(), request.allowedCustomerIds());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{clientName}/rotate")
    @Operation(summary = "Rotate the API key for an existing client — old key is immediately invalidated")
    @ApiResponses({
        @ApiResponse(responseCode = "200"),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Insufficient role — ADMIN required",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Client name not found",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiKeyRotationResponse> rotate(@PathVariable String clientName) {
        return ResponseEntity.ok(apiKeyAdminService.rotate(clientName));
    }

    @PatchMapping("/{clientName}/status")
    @Operation(summary = "Activate or deactivate an API key without deleting it")
    @ApiResponses({
        @ApiResponse(responseCode = "200"),
        @ApiResponse(responseCode = "400", description = "Missing or null 'active' field",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Insufficient role — ADMIN required",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Client name not found",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiKeyMetadataResponse> setStatus(
            @PathVariable String clientName,
            @Valid @RequestBody SetActiveRequest request) {
        return ResponseEntity.ok(apiKeyAdminService.setActive(clientName, request.active()));
    }
}
