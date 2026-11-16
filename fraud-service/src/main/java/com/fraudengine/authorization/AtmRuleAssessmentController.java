package com.fraudengine.authorization;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Internal, authenticated ATM-specific synthetic fraud assessment.
 * Do not proxy merchant V1 /evaluations/assess, since it requires MCC data.
 * Caller is responsible for independently trusted terminal/account context;
 * never infer these values from ISO wire fields.
 */
@RestController
@RequestMapping("/api/v2/atm/assessments")
public final class AtmRuleAssessmentController {
    private final AtmRuleAssessmentService policy;

    public AtmRuleAssessmentController(AtmRuleAssessmentService policy) {
        this.policy = policy;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasRole('SYSTEM')")
    public AtmRuleAssessmentService.Response assess(
            @Valid @RequestBody AtmRuleAssessmentService.Request request) {
        return policy.assess(request);
    }
}
