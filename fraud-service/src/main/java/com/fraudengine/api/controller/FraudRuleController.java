package com.fraudengine.api.controller;

import com.fraudengine.api.dto.request.RuleConfigUpdateRequest;
import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.domain.service.FraudRuleQueryService;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.List;

@Validated
@RestController
@RequestMapping("/api/v1/rules")
@Tag(name = "Fraud Rules", description = "Inspect and configure fraud rules")
public class FraudRuleController {

    private final FraudRuleQueryService fraudRuleQueryService;
    private final RuleConfigService ruleConfigService;

    public FraudRuleController(FraudRuleQueryService fraudRuleQueryService, RuleConfigService ruleConfigService) {
        this.fraudRuleQueryService = fraudRuleQueryService;
        this.ruleConfigService = ruleConfigService;
    }

    @GetMapping
    @Operation(summary = "List all active fraud rules with name, description, and current weight")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<List<RuleMetadataResponse>> activeRules() {
        return ResponseEntity.ok(fraudRuleQueryService.activeRules());
    }

    @GetMapping("/{ruleName}/config")
    @Operation(summary = "Get the current weight, enabled status, and parameters for a rule")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<RuleConfigResponse> getConfig(
            @PathVariable @Pattern(regexp = "[A-Z_]+", message = "ruleName must be uppercase letters and underscores") String ruleName) {
        return ruleConfigService.findByRuleName(ruleName)
                .map(ResponseEntity::ok)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No config found for rule: " + ruleName));
    }

    @PutMapping("/{ruleName}/config")
    @Operation(summary = "Update the weight, enabled flag, and threshold parameters of a rule at runtime")
    @ApiResponses({
        @ApiResponse(responseCode = "200"),
        @ApiResponse(responseCode = "400", description = "Validation error — weight out of range or oversized parameter key/value",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Insufficient role — RISK_MANAGER or ADMIN required",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Rule name not found",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<RuleConfigResponse> updateConfig(
            @PathVariable @Pattern(regexp = "[A-Z_]+", message = "ruleName must be uppercase letters and underscores") String ruleName,
            @Valid @RequestBody RuleConfigUpdateRequest request) {
        RuleConfigResponse updated = ruleConfigService.update(
                ruleName, request.weight(), request.enabled(), request.parameters());
        return ResponseEntity.ok(updated);
    }
}
