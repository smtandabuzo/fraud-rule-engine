// @vitest-environment node
import {createServer} from "node:http";
import {afterAll, beforeAll, beforeEach, describe, expect, it, vi} from "vitest";
import {createApp} from "./index.js";

const token = "test-only-atm-history-private-token-at-least-32";
let server;
let baseUrl;
const upstream = vi.fn();

describe("signed-in read-only ATM payment history BFF", () => {
    beforeAll(async () => {
        const app = createApp({
            settings: {
                apiBaseUrl: new URL("http://fraud.test/"),
                apiKey: "test-risk-api-key",
                actorAssertionSecret: "test-actor-assertion-secret-at-least-32bytes",
                paymentHistoryUrl: new URL("http://payment-history-api:19091"),
                paymentHistoryToken: token,
                issuer: new URL("http://localhost:8180/realms/fraud-local"),
                publicOrigin: new URL("http://localhost"),
            },
            oidcClient: {},
            sessionMiddleware: (req, _res, next) => {
                const role = req.get("X-Test-Role");
                req.session = role ? {user: {sub: "test-sub", roles: [role]}} : {};
                next();
            },
            fetchImpl: upstream,
            isProduction: false,
        });
        server = createServer(app);
        await new Promise((resolve) => server.listen(0, "127.0.0.1", resolve));
        baseUrl = `http://127.0.0.1:${server.address().port}`;
    });
    afterAll(async () => await new Promise((resolve) => server.close(resolve)));
    beforeEach(() => upstream.mockReset());

    it("rejects unauthenticated browser and disallowed editor", async () => {
        expect((await fetch(`${baseUrl}/bff/atm/payments`)).status).toBe(401);
        expect((await fetch(`${baseUrl}/bff/atm/payments`, {headers: {"X-Test-Role": "SSO_Editor"}})).status).toBe(403);
        expect(upstream).not.toHaveBeenCalled();
    });

    it("fetches actual payment read-model through internal token without leaking it", async () => {
        upstream.mockResolvedValueOnce(new Response(JSON.stringify({
            source: "payment_lifecycle",
            payments: [{paymentId: "p1", rrn: "SYN000000001", amountMinor: 50000,
                authorizationStatus: "APPROVED", issuerResponseCode: "00", stan: 1,
                dispenseStatus: "NOT_STARTED", reversalStatus: "NOT_REQUIRED",
                terminalId: "ATM00001", updatedAt: "2026-11-18T17:00:00Z",
                request_fingerprint: "NEVER-LEAK-THIS"}]
        }), {status: 200, headers: {"Content-Type": "application/json"}}));
        const res = await fetch(`${baseUrl}/bff/atm/payments?rrn=SYN000000001`, {
            headers: {"X-Test-Role": "SSO_Admin"}
        });
        expect(res.status).toBe(200);
        const body = await res.text();
        expect(body).toContain("SYN000000001");
        expect(body).not.toContain("NEVER-LEAK-THIS");
        expect(body).not.toContain(token);
        expect(upstream.mock.calls[0][0].pathname).toBe("/internal/atm/payments");
        expect(upstream.mock.calls[0][0].searchParams.get("rrn")).toBe("SYN000000001");
        expect(upstream.mock.calls[0][1].headers.Authorization).toBe(`Bearer ${token}`);
    });

    it("fails closed on invalid RRN without upstream call", async () => {
        const res = await fetch(`${baseUrl}/bff/atm/payments?rrn=BAD`, {
            headers: {"X-Test-Role": "SSO_RiskManager"}
        });
        expect(res.status).toBe(400);
        expect(upstream).not.toHaveBeenCalled();
    });
});
