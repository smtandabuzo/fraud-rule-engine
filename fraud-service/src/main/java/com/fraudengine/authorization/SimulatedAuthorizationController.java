package com.fraudengine.authorization;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * Synthetic, internal-only JSON interface. NOT an ISO 8583 wire endpoint or issuer authorization.
 * Callers supply simulation-only context; no actual balance lookup or cash dispense occurs.
 */
@RestController
@RequestMapping("/api/v1/simulated-authorizations")
public class SimulatedAuthorizationController {
    private final DurableSimulatedAuthorizationService service;

    public SimulatedAuthorizationController(DurableSimulatedAuthorizationService service) {
        this.service = service;
    }

    public record AuthorizationCommand(
            @NotNull IsoAuthorizationRequest request,
            @NotNull SimulatedAuthorizationWorkflow.SimulationContext context) {}

    @PostMapping
    @PreAuthorize("hasRole('SYSTEM')")
    public IsoAuthorizationResponse authorize(@Valid @RequestBody AuthorizationCommand command) {
        try {
            return service.authorize(command.request(), command.context());
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid synthetic authorization input");
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Conflicting synthetic authorization replay");
        }
    }
}
