package com.fraudengine.api.controller;

import com.fraudengine.api.dto.request.TransactionAssessmentRequest;
import com.fraudengine.api.dto.response.FraudEvaluationResponse;
import com.fraudengine.domain.model.Transaction;
import com.fraudengine.domain.service.FraudEvaluationQueryService;
import com.fraudengine.domain.service.FraudEvaluationService;
import com.fraudengine.domain.service.FraudRuleQueryService;
import com.fraudengine.api.dto.response.EvaluationStatsResponse;
import com.fraudengine.exception.ErrorResponse;
import com.fraudengine.persistence.mapper.FraudEvaluationMapper;
import com.fraudengine.security.ValidatedApiKey;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/v1/evaluations")
@Tag(name = "Fraud Evaluations", description = "Submit and retrieve fraud evaluation results")
public class FraudEvaluationController {

    private final FraudEvaluationService fraudEvaluationService;
    private final FraudEvaluationQueryService fraudEvaluationQueryService;
    private final FraudRuleQueryService fraudRuleQueryService;
    private final FraudEvaluationMapper fraudEvaluationMapper;

    public FraudEvaluationController(
            FraudEvaluationService fraudEvaluationService,
            FraudEvaluationQueryService fraudEvaluationQueryService,
            FraudRuleQueryService fraudRuleQueryService,
            FraudEvaluationMapper fraudEvaluationMapper) {
        this.fraudEvaluationService = fraudEvaluationService;
        this.fraudEvaluationQueryService = fraudEvaluationQueryService;
        this.fraudRuleQueryService = fraudRuleQueryService;
        this.fraudEvaluationMapper = fraudEvaluationMapper;
    }

    @PostMapping("/assess")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Synchronously evaluate a transaction for fraud")
    @ApiResponses({
        @ApiResponse(responseCode = "201"),
        @ApiResponse(responseCode = "400", description = "Validation error — field constraint violated",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Insufficient role",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "409", description = "Duplicate transactionId — already evaluated",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasAnyRole('FRAUD_ANALYST', 'RISK_MANAGER', 'ADMIN', 'SYSTEM')")
    public FraudEvaluationResponse assess(@Valid @RequestBody TransactionAssessmentRequest request) {
        Transaction transaction = new Transaction(
                request.transactionId(), request.externalRef(), request.customerId(),
                request.accountId(), request.merchantId(), request.merchantCategory(),
                request.amount(), request.currency(), request.countryCode(),
                request.ipAddress(), request.occurredAt()
        );
        return fraudEvaluationMapper.toResponse(fraudEvaluationService.evaluate(transaction));
    }

    @GetMapping("/{evaluationId}")
    @Operation(summary = "Retrieve a single evaluation with full rule breakdown")
    @ApiResponses({
        @ApiResponse(responseCode = "200"),
        @ApiResponse(responseCode = "401", description = "Missing or invalid API key",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "403", description = "Insufficient role or evaluation outside caller's customer scope",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class))),
        @ApiResponse(responseCode = "404", description = "Evaluation not found",
                content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    })
    @PreAuthorize("hasAnyRole('FRAUD_ANALYST', 'RISK_MANAGER', 'ADMIN', 'AUDITOR')")
    public FraudEvaluationResponse findById(@PathVariable UUID evaluationId,
            @AuthenticationPrincipal ValidatedApiKey apiKey) {
        return fraudEvaluationMapper.toResponse(
                fraudEvaluationQueryService.findById(evaluationId, apiKey.allowedCustomerIds()));
    }

    @GetMapping
    @Operation(summary = "Paginated list of evaluations, optionally filtered by decision or customerId")
    @PreAuthorize("hasAnyRole('FRAUD_ANALYST', 'RISK_MANAGER', 'ADMIN', 'AUDITOR')")
    public Page<FraudEvaluationResponse> findAll(
            @RequestParam(required = false)
            @Pattern(regexp = "APPROVED|FLAGGED|BLOCKED", message = "decision must be APPROVED, FLAGGED, or BLOCKED")
            String decision,
            @RequestParam(required = false)
            @Size(max = 64, message = "customerId must not exceed 64 characters")
            String customerId,
            @PageableDefault(size = 20, sort = "evaluatedAt") Pageable pageable,
            @AuthenticationPrincipal ValidatedApiKey apiKey) {
        return fraudEvaluationQueryService.findAll(decision, customerId, pageable, apiKey.allowedCustomerIds())
                .map(fraudEvaluationMapper::toResponse);
    }

    @GetMapping("/stats")
    @Operation(summary = "Aggregate statistics: counts by decision and average risk score")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<EvaluationStatsResponse> stats() {
        return ResponseEntity.ok(fraudRuleQueryService.stats());
    }
}
