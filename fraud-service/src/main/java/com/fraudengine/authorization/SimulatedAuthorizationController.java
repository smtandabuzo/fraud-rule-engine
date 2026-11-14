package com.fraudengine.authorization;

import jakarta.validation.Valid;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.QueryTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
    private static final Logger log = LoggerFactory.getLogger(SimulatedAuthorizationController.class);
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
        } catch (CannotAcquireLockException | QueryTimeoutException ex) {
            // The database outcome may be unconfirmed; a timeout is not a decline.
            // A caller may retry with the exact same identity and simulation context.
            // Avoid logging exception details that may contain sensitive identifiers.
            log.warn("Synthetic authorization outcome unconfirmed; identical replay may be retried");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Synthetic authorization outcome unknown; retry identical request");
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid synthetic authorization input");
        } catch (IllegalStateException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Conflicting synthetic authorization replay");
        } catch (RuntimeException ex) {
            // Deliberately do not log the exception or its message: downstream exceptions
            // may embed customer, payment or authentication details in their stack traces.
            log.error("Synthetic authorization processing failed; sensitive exception details suppressed");
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Synthetic authorization processing failed");
        }
    }
}
