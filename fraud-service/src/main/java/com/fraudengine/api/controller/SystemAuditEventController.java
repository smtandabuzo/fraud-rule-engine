package com.fraudengine.api.controller;

import com.fraudengine.api.dto.request.UserActivityAuditRequest;
import com.fraudengine.api.dto.response.SystemAuditEventResponse;
import com.fraudengine.domain.service.SystemAuditEventService;
import com.fraudengine.domain.service.SystemAuditQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/audit-events")
public class SystemAuditEventController {

    private final SystemAuditQueryService queryService;
    private final SystemAuditEventService eventService;

    public SystemAuditEventController(SystemAuditQueryService queryService, SystemAuditEventService eventService) {
        this.queryService = queryService;
        this.eventService = eventService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('AUDITOR', 'RISK_MANAGER', 'ADMIN')")
    public Page<SystemAuditEventResponse> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return queryService.findEvents(page, size);
    }

    @PostMapping("/activity")
    @PreAuthorize("hasAnyRole('RISK_MANAGER', 'ADMIN')")
    public ResponseEntity<Void> recordUserActivity(@Valid @RequestBody UserActivityAuditRequest request) {
        eventService.recordUserActivity(request.actionType(), request.targetResourceId());
        return ResponseEntity.noContent().build();
    }
}
