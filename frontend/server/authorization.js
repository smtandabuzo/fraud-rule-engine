export const APP_ROLES = Object.freeze(["SSO_Admin", "SSO_RiskManager", "SSO_Auditor", "SSO_Editor", "User"]);

const ROLE_PERMISSIONS = Object.freeze({
  SSO_Admin: new Set([
    "evaluation:read",
    "payment:read",
    "evaluation:submit",
    "rule:read",
    "rule:propose",
    "rule:approve",
    "audit:read",
    "access:manage",
  ]),
  SSO_RiskManager: new Set([
    "payment:read",
    "evaluation:read",
    "evaluation:submit",
    "rule:read",
    "rule:propose",
    "rule:approve",
    "audit:read",
  ]),
  SSO_Auditor: new Set(["payment:read", "evaluation:read", "rule:read", "audit:read"]),
  SSO_Editor: new Set([
    "evaluation:read",
    "evaluation:submit",
    "rule:read",
  ]),
  User: new Set(["evaluation:read", "rule:read"]),
});

export function hasPermission(user, permission) {
  return Boolean(user && user.roles.some((role) => ROLE_PERMISSIONS[role]?.has(permission)));
}
