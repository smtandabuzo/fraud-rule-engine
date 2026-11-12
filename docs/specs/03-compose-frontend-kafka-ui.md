# Task: Run Frontend and Kafka UI from the Default Compose Stack

## Scope
- **Target Layer:** `all`
- **Modules:** `frontend`, Docker Compose, local development documentation
- **Status:** Implementation and local Podman Compose runtime verified; rebuilt frontend and fraud-service containers are healthy. User confirmed successful interactive SSO sign-in before adding activity-audit forwarding. Later Docker Compose V2 manual browser verification established invalid-state callback HTTP 400, authenticated refresh continuity, BFF-only restart continuity with Redis running, and logout unauthenticated response; full automated OIDC/PKCE/Redis lifecycle remains unverified.

## Key Entry Points (For IntelliJ MCP Lookup)
- `docker-compose.yml`
- `frontend/Dockerfile`
- `frontend/server/index.js`
- `frontend/server/index.test.js`
- `frontend/keycloak/fraud-local-realm.json`
- `README.md` (Running locally)

## Requirements
- [x] Plain `docker compose up -d` includes Keycloak and a built React/Express frontend-BFF; the BFF serves the UI and keeps the backend API key server-side.
- [x] The BFF is configured for Redis, API gateway, and Keycloak Compose endpoints while browser redirects and the issuer use public `localhost` URLs.
- [x] Kafka UI is configured with fixed-address host mappings for the Kafka broker and Schema Registry.
- [x] Update local setup documentation with the all-in-one Compose command, URLs, and existing API-key requirements.

## Constraints & Guardrails
- Manage containers and images through Podman Desktop. Any Docker-compatible Compose command must explicitly target Podman's socket, not a separate Docker Engine.
- Preserve existing PostgreSQL and Pact database volumes; do not prune or remove volumes.
- Keep the API key in the BFF/server environment and never expose it to frontend browser code.
- Keep the local OIDC issuer consistent with the issuer claim while routing BFF network requests to the internal Keycloak address.
- Continue using JPA/Hibernate for service schemas; do not add Flyway migrations.
- The Compose session-secret fallback and seeded Keycloak credentials are development-only; production deployments must supply managed secrets and HTTPS endpoints.
- A prior frontend startup failed because a host Vite process already occupied port `5173`; after stopping that specific process, the default Compose stack started successfully. Avoid running a separate host Vite server on the same port while using the Compose frontend.

## Out of Scope
- Changing the existing database schema, API-key records, or Kafka topic/security configuration.
- Replacing the frontend's production OIDC provider or its local-only realm credentials.

## Acceptance & Test Criteria
- [x] Frontend Vitest tests pass, including the public-to-internal OIDC request mapping and Vite production build.
- [x] `docker compose config --quiet` succeeds with `DOCKER_HOST` set to the Podman Desktop socket.
- [x] Start the default stack through Podman Compose; frontend `/healthz` returns `200`, the UI returns `200`, the BFF login route redirects to the public Keycloak authorization URL, and public Keycloak discovery returns `200`.
- [x] Recreate only the frontend and fraud-service containers with their rebuilt images, preserving dependencies and named volumes; frontend `/healthz` returns `UP`, the UI returns `200`, the login route redirects to Keycloak, and both updated containers report healthy.
- [x] Kafka UI cluster topic API returns `200` and lists `transaction.received` and `transaction.received.DLT`.
- [x] Existing PostgreSQL and Pact named volumes remain attached to their database containers with their original names, creation timestamps, and mountpoints; no volumes were removed or pruned.
- [x] Interactive browser SSO sign-in completed successfully (user-confirmed before the activity-audit change).
- [ ] PARTIAL — updated callback exercised in a real browser (invalid state rejected with HTTP 400), session survived refresh and BFF-only restart, and logout invalidated browser authentication with a Redis key-count decrease. Automated end-to-end OIDC/PKCE and Redis lifecycle integration coverage remains open.
