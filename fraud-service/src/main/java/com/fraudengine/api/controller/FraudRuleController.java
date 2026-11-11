package com.fraudengine.api.controller;

import com.fraudengine.api.dto.request.RuleConfigUpdateRequest;
import com.fraudengine.api.dto.response.RuleConfigResponse;
import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.api.dto.response.RuleStatsResponse;
import com.fraudengine.api.dto.response.SystemChangeProposalResponse;
import com.fraudengine.domain.service.FraudRuleQueryService;
import com.fraudengine.domain.service.RuleConfigService;
import com.fraudengine.domain.service.SystemChangeProposalService;
import com.fraudengine.exception.ErrorResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@Validated
@RestController
@RequestMapping("/api/v1/rules")
@Tag(name = "Fraud Rules", description = "Inspect and configure fraud rules")
public class FraudRuleController {

    private final FraudRuleQueryService fraudRuleQueryService;
    private final RuleConfigService ruleConfigService;
    private final SystemChangeProposalService proposalService;

    public FraudRuleController(FraudRuleQueryService fraudRuleQueryService, RuleConfigService ruleConfigService,
                               SystemChangeProposalService proposalService) {
        this.fraudRuleQueryService = fraudRuleQueryService;
        this.ruleConfigService = ruleConfigService;
        this.proposalService = proposalService;
    }

    @GetMapping
    @Operation(summary = "List all active fraud rules with name, description, and current weight")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<List<RuleMetadataResponse>> activeRules() {
        return ResponseEntity.ok(fraudRuleQueryService.activeRules());
    }

    @GetMapping("/configs")
    @Operation(summary = "List the current configuration for every fraud rule, including disabled rules")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<Map<String, RuleConfigResponse>> ruleConfigs() {
        return ResponseEntity.ok(ruleConfigService.loadAll());
    }

    @GetMapping("/stats")
    @Operation(summary = "Rule counts by category, including total and active rules")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<RuleStatsResponse> stats() {
        return ResponseEntity.ok(fraudRuleQueryService.ruleStats());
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
    @Operation(summary = "Propose a weight, enabled flag, or threshold parameter change")
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Rule change proposal created"),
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
    public ResponseEntity<SystemChangeProposalResponse> updateConfig(
            @PathVariable @Pattern(regexp = "[A-Z_]+", message = "ruleName must be uppercase letters and underscores") String ruleName,
            @Valid @RequestBody RuleConfigUpdateRequest request) {
        SystemChangeProposalResponse proposal = proposalService.propose(ruleName, request);
        return ResponseEntity.accepted().body(proposal);
    }

    @PostMapping("/{ruleName}/proposals")
    @Operation(summary = "Create a pending proposal for a rule configuration change")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<SystemChangeProposalResponse> proposeConfig(
            @PathVariable @Pattern(regexp = "[A-Z_]+", message = "ruleName must be uppercase letters and underscores") String ruleName,
            @Valid @RequestBody RuleConfigUpdateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(proposalService.propose(ruleName, request));
    }
}
