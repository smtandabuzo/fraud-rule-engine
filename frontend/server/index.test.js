// @vitest-environment node

import {createServer} from "node:http";
import {afterAll, beforeAll, beforeEach, describe, expect, it, vi} from "vitest";
import * as oidc from "openid-client";
import {createApp, createOidcDiscoveryOptions} from "./index.js";

vi.mock("openid-client", async (importOriginal) => {
    const actual = await importOriginal();
    return {...actual, authorizationCodeGrant: vi.fn()};
});

const apiKey = "server-only-risk-management-key";
const csrfToken = "test-csrf-token";
let server;
let baseUrl;
const fraudApiFetch = vi.fn();
let logoutSaveCalls = 0;

describe("OIDC discovery networking", () => {
    it("uses the public issuer for browser URLs and the internal origin for server requests", async () => {
        const fetchImpl = vi.fn().mockResolvedValue(new Response("{}"));
        const options = createOidcDiscoveryOptions(
            new URL("http://localhost:8180/realms/fraud-local"),
            false,
            new URL("http://keycloak:8080"),
            fetchImpl,
        );

        await options[oidc.customFetch]("http://localhost:8180/realms/fraud-local/.well-known/openid-configuration");
        await options[oidc.customFetch]("https://example.test/keys");

        expect(fetchImpl.mock.calls[0][0].href)
            .toBe("http://keycloak:8080/realms/fraud-local/.well-known/openid-configuration");
        expect(fetchImpl.mock.calls[1][0]).toBe("https://example.test/keys");
    });
});

function request(pathname, {role, subject, csrf, method = "GET", body, logoutState, oidcFlow, forwardedActor} = {}) {
    const headers = {};
    if (role) headers["X-Test-Role"] = role;
    if (subject) headers["X-Test-Subject"] = subject;
    if (forwardedActor) headers["X-Actor-ID"] = forwardedActor;
    if (csrf) headers["X-CSRF-Token"] = csrf;
    if (logoutState) headers["X-Test-Logout-State"] = logoutState;
    if (oidcFlow) headers["X-Test-OIDC-Flow"] = "true";
    if (body !== undefined) headers["Content-Type"] = "application/json";
    return fetch(`${baseUrl}${pathname}`, {
        method,
        redirect: "manual",
        headers,
        ...(body === undefined ? {} : {body: JSON.stringify(body)}),
    });
}

describe("BFF route security and upstream contract (stub sessions; no real OIDC/Redis integration)", () => {
    beforeAll(async () => {
        const app = createApp({
            settings: {
                apiBaseUrl: new URL("http://fraud-api.test/"),
                apiKey,
                actorAssertionSecret: "unit-test-actor-assertion-secret-32bytes",
                clientId: "fraudops-test",
                issuer: new URL("http://localhost:8180/realms/fraud-local"),
                logoutRedirectUri: "http://localhost/logout",
                publicOrigin: new URL("http://localhost/"),
                redirectUri: "http://localhost/callback",
            },
            oidcClient: {
                serverMetadata: () => ({end_session_endpoint: "http://keycloak.test/logout"}),
            },
            sessionMiddleware: (req, _res, next) => {
                const role = req.get("X-Test-Role");
                // Even unauthenticated requests have a session object in express-session.
                // The stub must model this for callbacks without an OIDC login flow.
                req.session = {};
                if (role) {
                    req.session = {
                        user: {sub: req.get("X-Test-Subject") ?? "test-user", roles: [role], idToken: "test-id-token"},
                        csrfToken,
                        logoutState: req.get("X-Test-Logout-State"),
                        ...(req.get("X-Test-OIDC-Flow") ? {
                            oidc: {state: "expected-state", nonce: "expected-nonce", codeVerifier: "verifier"},
                        } : {}),
                        regenerate(callback) {
                            req.session = {
                                save(done) {
                                    done();
                                },
                            };
                            callback();
                        },
                        save(callback) {
                            logoutSaveCalls += 1;
                            callback();
                        },
                        destroy(callback) {
                            callback();
                        },
                    };
                }
                next();
            },
            fetchImpl: fraudApiFetch,
        });
        server = createServer(app);
        await new Promise((resolve, reject) => {
            server.once("error", reject);
            server.listen(0, "127.0.0.1", resolve);
        });
        baseUrl = `http://127.0.0.1:${server.address().port}`;
    });

    afterAll(async () => {
        await new Promise((resolve, reject) => {
            server.close((error) => error ? reject(error) : resolve());
        });
    });

    beforeEach(() => {
        fraudApiFetch.mockReset();
        oidc.authorizationCodeGrant.mockReset();
        logoutSaveCalls = 0;
    });

    it("allows the configured OIDC issuer for logout form redirects without opening form-action globally", async () => {
        const response = await request("/auth/logout", {
            role: "SSO_Admin",
            csrf: csrfToken,
            method: "POST",
        });

        expect(response.status).toBe(303);
        const policy = response.headers.get("content-security-policy");
        expect(policy).toContain("form-action 'self' http://localhost:8180");
        expect(policy).not.toContain("form-action *");
    });

    it("rejects state-changing requests without a valid CSRF token", async () => {
        const response = await request("/bff/evaluations/assess", {
            role: "SSO_Editor",
            method: "POST",
            body: {transactionId: "txn-1"},
        });

        expect(response.status).toBe(403);
        expect(await response.json()).toMatchObject({error: "CSRF_REJECTED"});
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("rejects a non-string CSRF token without forwarding the request", async () => {
        const response = await request("/bff/evaluations/assess", {
            role: "SSO_Editor",
            method: "POST",
            body: {transactionId: "txn-1", csrf_token: {unexpected: true}},
        });

        expect(response.status).toBe(403);
        expect(await response.json()).toMatchObject({error: "CSRF_REJECTED"});
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("rejects sign-out without a valid CSRF token", async () => {
        const response = await request("/auth/logout", {
            role: "SSO_Admin",
            method: "POST",
        });

        expect(response.status).toBe(403);
        expect(await response.json()).toMatchObject({error: "CSRF_REJECTED"});
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("persists logout state before redirecting to the identity provider", async () => {
        const response = await request("/auth/logout", {
            role: "SSO_Admin",
            csrf: csrfToken,
            method: "POST",
        });

        expect(response.status).toBe(303);
        expect(logoutSaveCalls).toBe(1);
        const target = new URL(response.headers.get("location"));
        expect(target.origin).toBe("http://keycloak.test");
        expect(target.searchParams.get("state")).toBeTruthy();
        expect(target.searchParams.get("post_logout_redirect_uri")).toBe("http://localhost/logout");
    });

    it("rejects an unsolicited OIDC callback without a login flow", async () => {
        const response = await request("/auth/callback?code=invalid&state=invalid");
        expect(response.status).toBe(400);
        expect(await response.text()).toContain("sign-in session expired");
        expect(oidc.authorizationCodeGrant).not.toHaveBeenCalled();
    });

    it("rejects a mismatched OIDC state without exchanging the code", async () => {
        const response = await request("/auth/callback?code=invalid&state=incorrect-state", {
            role: "SSO_Admin",
            oidcFlow: true,
        });
        expect(response.status).toBe(400);
        expect(await response.json()).toMatchObject({error: "INVALID_OIDC_CALLBACK"});
        expect(oidc.authorizationCodeGrant).not.toHaveBeenCalled();
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("rejects a missing authorization code before token exchange", async () => {
        const response = await request("/auth/callback?state=expected-state", {
            role: "SSO_Admin",
            oidcFlow: true,
        });
        expect(response.status).toBe(400);
        expect(await response.json()).toMatchObject({error: "INVALID_OIDC_CALLBACK"});
        expect(oidc.authorizationCodeGrant).not.toHaveBeenCalled();
    });

    it("keeps a failed token exchange as an upstream error", async () => {
        oidc.authorizationCodeGrant.mockRejectedValue(new Error("token endpoint unavailable"));
        const response = await request("/auth/callback?code=auth-code&state=expected-state", {
            role: "SSO_Admin",
            oidcFlow: true,
        });
        expect(response.status).toBe(502);
        expect(await response.json()).toMatchObject({error: "UPSTREAM_FAILURE"});
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("records successful SSO sign-in using the authenticated actor", async () => {
        oidc.authorizationCodeGrant.mockResolvedValue({
            claims: () => ({sub: "test-user", name: "Test User", realm_access: {roles: ["SSO_Admin"]}}),
            id_token: "test-id-token",
        });
        fraudApiFetch.mockResolvedValue(new Response(null, {status: 204}));

        const response = await request("/auth/callback?code=auth-code&state=expected-state", {
            role: "SSO_Admin",
            oidcFlow: true,
        });

        expect(response.status).toBe(302);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname).toBe("/api/v1/audit-events/activity");
        expect(JSON.parse(fraudApiFetch.mock.calls[0][1].body)).toEqual({actionType: "USER_SIGNED_IN"});
        expect(fraudApiFetch.mock.calls[0][1].headers["X-Actor-ID"]).toBe("test-user");
        expect(fraudApiFetch.mock.calls[0][1].headers["X-Actor-Roles"]).toBe("SSO_Admin");
    });

    it("records SSO sign-out only after the logout state is verified", async () => {
        fraudApiFetch.mockResolvedValue(new Response(null, {status: 204}));

        const response = await request("/auth/logout/callback?state=verified-state", {
            role: "SSO_Admin",
            logoutState: "verified-state",
        });

        expect(response.status).toBe(302);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname).toBe("/api/v1/audit-events/activity");
        expect(JSON.parse(fraudApiFetch.mock.calls[0][1].body)).toEqual({actionType: "USER_SIGNED_OUT"});
        expect(fraudApiFetch.mock.calls[0][1].headers["X-Actor-ID"]).toBe("test-user");
    });

    it("does not record an unverified SSO logout callback", async () => {
        const response = await request("/auth/logout/callback?state=unexpected-state", {
            role: "SSO_Admin",
            logoutState: "expected-state",
        });

        expect(response.status).toBe(400);
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("enforces SSO role permissions before forwarding a validly signed request", async () => {
        const response = await request("/bff/evaluations/assess", {
            role: "User",
            csrf: csrfToken,
            method: "POST",
            body: {transactionId: "txn-1"},
        });

        expect(response.status).toBe(403);
        expect(await response.json()).toMatchObject({error: "FORBIDDEN"});
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });


    it("denies ATM payment history to users without payment:read before upstream", async () => {
        const res = await request("/bff/atm/payments", {role: "SSO_Editor"});
        expect(res.status).toBe(403);
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("returns unavailable when optional ATM history service is not configured", async () => {
        const res = await request("/bff/atm/payments", {role: "SSO_Admin"});
        expect(res.status).toBe(503);
        expect(await res.json()).toMatchObject({error: "ATM_HISTORY_NOT_CONFIGURED"});
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("keeps the backend API key on the upstream request only", async () => {
        fraudApiFetch.mockResolvedValue(new Response(
            JSON.stringify({evaluationId: "evaluation-1"}),
            {status: 201, headers: {"Content-Type": "application/json"}},
        ));

        const response = await request("/bff/evaluations/assess", {
            role: "SSO_Editor",
            csrf: csrfToken,
            method: "POST",
            body: {transactionId: "txn-1"},
        });
        const browserBody = await response.text();
        const browserResponse = `${browserBody}\n${[...response.headers].join("\n")}`;

        expect(response.status).toBe(201);
        expect(fraudApiFetch).toHaveBeenCalledTimes(1);
        expect(fraudApiFetch.mock.calls[0][1].headers["X-API-Key"]).toBe(apiKey);
        expect(browserResponse).not.toContain(apiKey);
    });

    it("forwards an authenticated, CSRF-protected proposal with the session actor", async () => {
        fraudApiFetch.mockResolvedValue(new Response(
            JSON.stringify({proposalId: "proposal-1", status: "PENDING"}),
            {status: 201, headers: {"Content-Type": "application/json"}},
        ));

        const response = await request("/bff/rules/AMOUNT_THRESHOLD/proposals", {
            role: "SSO_RiskManager",
            csrf: csrfToken,
            method: "POST",
            body: {weight: 40, enabled: true, parameters: {threshold: "50000"}},
        });

        expect(response.status).toBe(201);
        expect(fraudApiFetch).toHaveBeenCalledTimes(1);
        const [url, options] = fraudApiFetch.mock.calls[0];
        expect(new URL(url).pathname).toBe("/api/v1/rules/AMOUNT_THRESHOLD/proposals");
        expect(options.headers["X-API-Key"]).toBe(apiKey);
        expect(options.headers["X-Actor-ID"]).toBe("test-user");
        expect(options.headers["X-Actor-Roles"]).toBe("SSO_RiskManager");
        expect(JSON.parse(options.body)).toEqual({weight: 40, enabled: true, parameters: {threshold: "50000"}});
    });

    it("signs distinct maker/checker session subjects and ignores supplied actor headers", async () => {
        fraudApiFetch
            .mockResolvedValueOnce(new Response(JSON.stringify({proposalId: "proposal-1", status: "PENDING"}), {status: 201}))
            .mockResolvedValueOnce(new Response(JSON.stringify({proposalId: "proposal-1", status: "APPROVED"}), {status: 200}));
        const proposed = await request("/bff/rules/AMOUNT_THRESHOLD/proposals", {
            role: "SSO_Admin", subject: "maker-oidc-sub", csrf: csrfToken, method: "POST",
            forwardedActor: "checker-oidc-sub",
            body: {weight: 50, enabled: true, parameters: {threshold: "50000"}},
        });
        const approved = await request("/bff/proposals/proposal-1/approve", {
            role: "SSO_Admin", subject: "checker-oidc-sub", csrf: csrfToken, method: "POST",
            forwardedActor: "maker-oidc-sub",
        });
        expect([proposed.status, approved.status]).toEqual([201, 200]);
        const [maker, checker] = fraudApiFetch.mock.calls.map(([, options]) => options.headers);
        expect(maker["X-Actor-ID"]).toBe("maker-oidc-sub");
        expect(checker["X-Actor-ID"]).toBe("checker-oidc-sub");
        expect(maker["X-Actor-Signature"]).toMatch(/^[0-9a-f]{64}$/);
        expect(checker["X-Actor-Signature"]).toMatch(/^[0-9a-f]{64}$/);
        expect(maker["X-Actor-Signature"]).not.toBe(checker["X-Actor-Signature"]);
        expect(maker["X-API-Key"]).toBe(apiKey);
        expect(checker["X-API-Key"]).toBe(apiKey);
    });

    it("protects audit events by role and forwards authorized reads", async () => {
        fraudApiFetch.mockResolvedValue(new Response(JSON.stringify({content: []}), {
            status: 200,
            headers: {"Content-Type": "application/json"},
        }));

        const denied = await request("/bff/audit-events", {role: "SSO_Editor"});
        expect(denied.status).toBe(403);
        expect(fraudApiFetch).not.toHaveBeenCalled();

        const allowed = await request("/bff/audit-events?page=0&size=10", {role: "SSO_Auditor"});
        expect(allowed.status).toBe(200);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname).toBe("/api/v1/audit-events");
        expect(new URL(fraudApiFetch.mock.calls[0][0]).searchParams.get("size")).toBe("10");
        expect(fraudApiFetch.mock.calls[0][1].headers["X-API-Key"]).toBe(apiKey);
    });

    it("only serves rule configuration through the authenticated BFF route", async () => {
        fraudApiFetch.mockResolvedValue(new Response(JSON.stringify({}), {
            status: 200,
            headers: {"Content-Type": "application/json"},
        }));

        const denied = await request("/bff/rule-configs", {role: "User"});
        expect(denied.status).toBe(403);
        expect(fraudApiFetch).not.toHaveBeenCalled();

        const editor = await request("/bff/rule-configs", {role: "SSO_Editor"});
        expect(editor.status).toBe(403);
        expect(fraudApiFetch).not.toHaveBeenCalled();

        const allowed = await request("/bff/rule-configs", {role: "SSO_RiskManager"});
        expect(allowed.status).toBe(200);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname).toBe("/api/v1/rules/configs");
        expect(fraudApiFetch.mock.calls[0][1].headers["X-API-Key"]).toBe(apiKey);
    });

    it("requires CSRF and approval permission before forwarding a decision", async () => {
        fraudApiFetch.mockResolvedValue(new Response(null, {status: 204}));
        const missingCsrf = await request("/bff/proposals/proposal-1/approve", {
            role: "SSO_Admin",
            method: "POST",
        });
        expect(missingCsrf.status).toBe(403);

        const editor = await request("/bff/proposals/proposal-1/approve", {
            role: "SSO_Editor",
            csrf: csrfToken,
            method: "POST",
        });
        expect(editor.status).toBe(403);
        expect(fraudApiFetch).toHaveBeenCalledTimes(1);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname)
            .toBe("/api/v1/audit-events/activity");
        expect(JSON.parse(fraudApiFetch.mock.calls[0][1].body))
            .toEqual({actionType: "RULE_ACTION_DENIED", targetResourceId: "RULE_PROPOSAL_APPROVE"});
    });

    it("audits editor proposal denial but never forwards the business mutation", async () => {
        fraudApiFetch.mockResolvedValue(new Response(null, {status: 204}));
        const create = await request("/bff/rules/AMOUNT_THRESHOLD/proposals", {
            role: "SSO_Editor", csrf: csrfToken, method: "POST",
            body: {weight: 40, enabled: true, parameters: {threshold: "50000"}},
        });
        expect(create.status).toBe(403);
        expect(await create.json()).toMatchObject({error: "FORBIDDEN"});
        const list = await request("/bff/proposals", {role: "SSO_Editor"});
        expect(list.status).toBe(403);
        expect(fraudApiFetch).toHaveBeenCalledTimes(1);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname)
            .toBe("/api/v1/audit-events/activity");
        expect(JSON.parse(fraudApiFetch.mock.calls[0][1].body))
            .toEqual({actionType: "RULE_ACTION_DENIED", targetResourceId: "RULE_PROPOSAL_CREATE"});
        expect(fraudApiFetch.mock.calls[0][1].headers["X-Actor-Roles"]).toBe("SSO_Editor");
    });

    it("rejects unauthenticated and CSRF-invalid rule changes without forwarding", async () => {
        const unauthenticated = await request("/bff/rules/AMOUNT_THRESHOLD/proposals", {
            csrf: csrfToken, method: "POST", body: {weight: 40, enabled: true, parameters: {threshold: "50000"}},
        });
        expect(unauthenticated.status).toBe(401);
        for (const path of [
            "/bff/rules/AMOUNT_THRESHOLD/proposals",
            "/bff/proposals/proposal-1/approve",
            "/bff/proposals/proposal-1/reject",
        ]) {
            const response = await request(path, {role: "SSO_RiskManager", method: "POST", body: {}});
            expect(response.status).toBe(403);
            expect(await response.json()).toMatchObject({error: "CSRF_REJECTED"});
        }
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("restricts and durably audits approval and rejection denied to all unauthorized roles", async () => {
        fraudApiFetch.mockResolvedValue(new Response(null, {status: 204}));
        for (const role of ["User", "SSO_Editor", "SSO_Auditor"]) {
            for (const action of ["approve", "reject"]) {
                const response = await request(`/bff/proposals/proposal-1/${action}`, {
                    role, csrf: csrfToken, method: "POST", body: {},
                });
                expect(response.status).toBe(403);
            }
        }
        expect(fraudApiFetch).toHaveBeenCalledTimes(6);
        for (const [url, options] of fraudApiFetch.mock.calls) {
            expect(new URL(url).pathname).toBe("/api/v1/audit-events/activity");
            expect(JSON.parse(options.body).actionType).toBe("RULE_ACTION_DENIED");
        }
    });

    it("records backend self-approval 403 as a separate signed denied-action audit, not a rule approval", async () => {
        fraudApiFetch
            .mockResolvedValueOnce(new Response(JSON.stringify({message: "Proposer cannot self-approve"}), {status: 403}))
            .mockResolvedValueOnce(new Response(null, {status: 204}));
        const response = await request("/bff/proposals/11111111-1111-4111-8111-111111111111/approve", {
            role: "SSO_Admin", subject: "same-maker", csrf: csrfToken, method: "POST", body: {},
        });
        expect(response.status).toBe(403);
        expect(fraudApiFetch).toHaveBeenCalledTimes(2);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname)
            .toBe("/api/v1/proposals/11111111-1111-4111-8111-111111111111/approve");
        expect(new URL(fraudApiFetch.mock.calls[1][0]).pathname)
            .toBe("/api/v1/audit-events/activity");
        expect(JSON.parse(fraudApiFetch.mock.calls[1][1].body))
            .toEqual({actionType: "RULE_ACTION_DENIED", targetResourceId: "RULE_PROPOSAL_APPROVE"});
        expect(fraudApiFetch.mock.calls[1][1].headers["X-Actor-ID"]).toBe("same-maker");
    });

    it("fails closed when the denied-action audit backend cannot persist an event", async () => {
        fraudApiFetch.mockResolvedValue(new Response(JSON.stringify({message: "error"}), {status: 503}));
        const response = await request("/bff/rules/AMOUNT_THRESHOLD/proposals", {
            role: "SSO_Editor", csrf: csrfToken, method: "POST",
            body: {weight: 40, enabled: true, parameters: {threshold: "50"}},
        });
        expect(response.status).toBe(503);
        expect(await response.json()).toMatchObject({error: "AUDIT_UNAVAILABLE"});
        expect(fraudApiFetch).toHaveBeenCalledTimes(1);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname)
            .toBe("/api/v1/audit-events/activity");
    });

    it("refuses unaudited or spoofed payment detail views if the private read model is absent", async () => {
        const response = await request(
            "/bff/atm/payments/11111111-1111-4111-8111-111111111111/access", {
                role: "SSO_Admin", csrf: csrfToken, method: "POST", body: {rrn: "E2E000000001"},
            });
        expect(response.status).toBe(503);
        expect(fraudApiFetch).not.toHaveBeenCalled();
    });

    it("forwards authorized rejection with the SSO reviewer identity and server-only API key", async () => {
        fraudApiFetch.mockResolvedValue(new Response(JSON.stringify({status: "REJECTED"}), {
            status: 200, headers: {"Content-Type": "application/json"},
        }));
        const response = await request("/bff/proposals/proposal-1/reject", {
            role: "SSO_Admin", csrf: csrfToken, method: "POST", body: {reason: "Invalid ATM threshold"},
        });
        expect(response.status).toBe(200);
        const [url, options] = fraudApiFetch.mock.calls[0];
        expect(new URL(url).pathname).toBe("/api/v1/proposals/proposal-1/reject");
        expect(options.headers["X-Actor-ID"]).toBe("test-user");
        expect(options.headers["X-Actor-Roles"]).toBe("SSO_Admin");
        expect(options.headers["X-API-Key"]).toBe(apiKey);
        expect(JSON.parse(options.body)).toEqual({reason: "Invalid ATM threshold"});
        expect(await response.text()).not.toContain(apiKey);
    });

    it("forwards authorized approvals with the reviewer identity", async () => {
        fraudApiFetch.mockResolvedValue(new Response(JSON.stringify({status: "APPROVED"}), {
            status: 200,
            headers: {"Content-Type": "application/json"},
        }));

        const response = await request("/bff/proposals/proposal-1/approve", {
            role: "SSO_RiskManager",
            csrf: csrfToken,
            method: "POST",
        });

        expect(response.status).toBe(200);
        expect(new URL(fraudApiFetch.mock.calls[0][0]).pathname)
            .toBe("/api/v1/proposals/proposal-1/approve");
        expect(fraudApiFetch.mock.calls[0][1].headers["X-Actor-ID"]).toBe("test-user");
        expect(fraudApiFetch.mock.calls[0][1].headers["X-Actor-Roles"]).toBe("SSO_RiskManager");
    });

    it("preserves upstream HTTP errors and converts transport failures to a safe 502", async () => {
        fraudApiFetch.mockResolvedValueOnce(new Response(
            JSON.stringify({message: "Fraud API unavailable"}),
            {status: 503, headers: {"Content-Type": "application/json"}},
        ));
        const upstreamResponse = await request("/bff/evaluations", {role: "User"});
        expect(upstreamResponse.status).toBe(503);
        expect(await upstreamResponse.json()).toEqual({message: "Fraud API unavailable"});

        fraudApiFetch.mockRejectedValueOnce(new Error("Connection refused"));
        const transportResponse = await request("/bff/evaluations", {role: "User"});
        expect(transportResponse.status).toBe(502);
        expect(await transportResponse.json()).toEqual({
            error: "UPSTREAM_FAILURE",
            message: "The requested service is temporarily unavailable.",
        });
    });
});
