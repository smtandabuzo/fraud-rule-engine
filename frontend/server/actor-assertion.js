import {createHmac} from "node:crypto";

/**
 * Only the server-side BFF signs verified OIDC-session actor claims.
 * Backend checks the signature against a *separate* shared secret.
 * This is intentionally not a browser token and never goes into responses.
 */
export function signActorAssertion({secret, clientName, actor, method, path, epochSeconds = Math.floor(Date.now() / 1000)}) {
    if (typeof secret !== "string" || Buffer.byteLength(secret, "utf8") < 32) {
        throw new Error("ACTOR_ASSERTION_SECRET must be at least 32 bytes for BFF actor forwarding");
    }
    if (!actor || !/^[A-Za-z0-9._:@-]{1,128}$/.test(actor.id)
        || !Array.isArray(actor.roles) || actor.roles.length < 1
        || !actor.roles.every((r) => ["SSO_Admin", "SSO_RiskManager", "SSO_Auditor", "SSO_Editor", "User"].includes(r))) {
        throw new Error("Cannot sign an unverified or malformed actor");
    }
    const roles = [...new Set(actor.roles)].join(",");
    const timestamp = String(epochSeconds);
    const canonical = ["v1", timestamp, clientName, method, path, actor.id, roles].join("\n");
    return {
        "X-Actor-ID": actor.id,
        "X-Actor-Roles": roles,
        "X-Actor-Timestamp": timestamp,
        "X-Actor-Signature": createHmac("sha256", secret).update(canonical, "utf8").digest("hex"),
    };
}
