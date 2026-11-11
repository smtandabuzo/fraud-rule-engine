package com.fraudengine.api.controller;

import com.fraudengine.api.dto.request.ProposalRejectionRequest;
import com.fraudengine.api.dto.response.SystemChangeProposalResponse;
import com.fraudengine.domain.service.SystemChangeProposalService;
import com.fraudengine.persistence.entity.ProposalStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/v1/proposals")
public class SystemChangeProposalController {

    private final SystemChangeProposalService proposalService;

    public SystemChangeProposalController(SystemChangeProposalService proposalService) {
        this.proposalService = proposalService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public Page<SystemChangeProposalResponse> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) ProposalStatus status) {
        return proposalService.findProposals(page, size, status);
    }

    @PostMapping("/{proposalId}/approve")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<SystemChangeProposalResponse> approve(@PathVariable UUID proposalId) {
        return ResponseEntity.ok(proposalService.approve(proposalId));
    }

    @PostMapping("/{proposalId}/reject")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<SystemChangeProposalResponse> reject(
            @PathVariable UUID proposalId,
            @Valid @RequestBody(required = false) ProposalRejectionRequest request) {
        String reason = request == null ? null : request.reason();
        return ResponseEntity.ok(proposalService.reject(proposalId, reason));
    }
}
