package com.fraudengine.api.controller;

import com.fraudengine.api.dto.response.RuleMetadataResponse;
import com.fraudengine.domain.service.FraudRuleQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/rules")
@Tag(name = "Fraud Rules", description = "Inspect active fraud rules")
public class FraudRuleController {

    private final FraudRuleQueryService fraudRuleQueryService;

    public FraudRuleController(FraudRuleQueryService fraudRuleQueryService) {
        this.fraudRuleQueryService = fraudRuleQueryService;
    }

    @GetMapping
    @Operation(summary = "List all active fraud rules with name, description, and maximum score")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<List<RuleMetadataResponse>> activeRules() {
        return ResponseEntity.ok(fraudRuleQueryService.activeRules());
    }
}
