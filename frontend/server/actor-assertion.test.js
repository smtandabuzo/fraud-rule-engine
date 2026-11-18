import {describe, expect, it} from "vitest";
import {createHmac} from "node:crypto";
import {signActorAssertion} from "./actor-assertion.js";

const secret = "unit-test-actor-assertion-secret-32bytes";

describe("OIDC actor assertions to backend", () => {
    it("binds verified subject and roles to client, method, path and timestamp", () => {
        const headers = signActorAssertion({
            secret, clientName: "risk-management", method: "POST",
            path: "/api/v1/proposals/p1/approve",
            actor: {id: "sso-sub-2", roles: ["SSO_RiskManager"]},
            epochSeconds: 1800000000,
        });
        expect(headers["X-Actor-ID"]).toBe("sso-sub-2");
        expect(headers["X-Actor-Roles"]).toBe("SSO_RiskManager");
        expect(headers["X-Actor-Timestamp"]).toBe("1800000000");
        const canonical = ["v1", "1800000000", "risk-management", "POST",
            "/api/v1/proposals/p1/approve", "sso-sub-2", "SSO_RiskManager"].join("\n");
        expect(headers["X-Actor-Signature"]).toBe(createHmac("sha256", secret).update(canonical).digest("hex"));
    });
    it("rejects missing secret, invalid identity or unsupported role", () => {
        const args = {secret, clientName:"risk-management", method:"POST",
            path:"/api/v1/proposals/p1/approve", actor:{id:"valid-id", roles:["SSO_Admin"]}};
        expect(() => signActorAssertion({...args, secret:""})).toThrow(/ACTOR_ASSERTION_SECRET/);
        expect(() => signActorAssertion({...args, actor:{id:"bad\nheader", roles:["SSO_Admin"]}})).toThrow();
        expect(() => signActorAssertion({...args, actor:{id:"valid-id", roles:["ADMIN"]}})).toThrow();
    });
});
