import { describe, expect, it } from "vitest";
import { hasPermission } from "./authorization.js";

describe("SSO role to fraud-domain permissions", () => {
  it("keeps editors able to submit assessments but not change rule configurations", () => {
    const user = { roles: ["SSO_Editor"] };
    expect(hasPermission(user, "evaluation:submit")).toBe(true);
    expect(hasPermission(user, "rule:propose")).toBe(false);
    expect(hasPermission(user, "rule:approve")).toBe(false);
  });

  it("keeps normal users read-only", () => {
    const user = { roles: ["User"] };
    expect(hasPermission(user, "evaluation:read")).toBe(true);
    expect(hasPermission(user, "rule:read")).toBe(true);
    expect(hasPermission(user, "evaluation:submit")).toBe(false);
    expect(hasPermission(user, "rule:propose")).toBe(false);
  });

  it("allows risk managers and admins to approve while keeping access management admin-only", () => {
    expect(hasPermission({ roles: ["SSO_Admin"] }, "rule:approve")).toBe(true);
    expect(hasPermission({ roles: ["SSO_Admin"] }, "rule:propose")).toBe(true);
    expect(hasPermission({ roles: ["SSO_RiskManager"] }, "rule:propose")).toBe(true);
    expect(hasPermission({ roles: ["SSO_RiskManager"] }, "rule:approve")).toBe(true);
    expect(hasPermission({ roles: ["SSO_Admin"] }, "access:manage")).toBe(true);
    expect(hasPermission({ roles: ["SSO_Editor"] }, "access:manage")).toBe(false);
    expect(hasPermission(undefined, "evaluation:read")).toBe(false);
  });

  it("restricts the immutable system audit view to audit-capable roles", () => {
    expect(hasPermission({ roles: ["SSO_Auditor"] }, "audit:read")).toBe(true);
    expect(hasPermission({ roles: ["SSO_RiskManager"] }, "audit:read")).toBe(true);
    expect(hasPermission({ roles: ["SSO_Editor"] }, "audit:read")).toBe(false);
  });
});

describe("ATM payment read permission", () => {
  it("allows audit/risk/admin and denies editor and ordinary user", () => {
    for (const role of ["SSO_Admin", "SSO_RiskManager", "SSO_Auditor"]) {
      expect(hasPermission({roles: [role]}, "payment:read")).toBe(true);
    }
    for (const role of ["SSO_Editor", "User"]) {
      expect(hasPermission({roles: [role]}, "payment:read")).toBe(false);
    }
  });
});
