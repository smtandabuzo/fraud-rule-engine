import { defineConfig, type Plugin } from "vite";
import react from "@vitejs/plugin-react";
import { admin, auditor, editor, dashboard, payment, blocked, historical } from "./e2e/spec16-fixtures";

// This config is NEVER part of the production frontend build or regular dev
// server. It runs only on fresh CI to serve synthetic BFF responses over the
// existing BrowserStack Local tunnel, avoiding unreliable remote WebKit route
// interception. Refuse execution outside the dedicated opt-in workflow.
if (process.env.CI !== "true" || process.env.GITHUB_ACTIONS !== "true"
    || process.env.SPEC16_BROWSER_CONTRACT !== "true") {
  throw new Error("Spec 16 synthetic BFF server requires isolated GitHub Actions opt-in");
}

function syntheticBff(): Plugin {
  return {
    name: "spec16-synthetic-bff-only",
    configureServer(server) {
      server.middlewares.use((req, res, next) => {
        const pathname = new URL(req.url ?? "/", "http://127.0.0.1:5173").pathname;
        if (pathname === "/__spec16/fixture") {
          // A real HTTP response creates the cookie in the remote Safari
          // browser's own cookie jar. Avoid Playwright CDP cookie injection,
          // which was not reliable on remote WebKit.
          const params = new URL(req.url ?? "/", "http://127.0.0.1:5173").searchParams;
          const selected = params.get("case");
          if (!["admin", "auditor", "editor", "unavailable"].includes(selected ?? "")) {
            res.statusCode = 400;
            res.end("Invalid isolated fixture");
            return;
          }
          res.statusCode = 302;
          res.setHeader("Set-Cookie", `spec16_case=${selected}; Path=/; HttpOnly; SameSite=Lax`);
          res.setHeader("Cache-Control", "no-store");
          res.setHeader("Location", "/");
          res.end();
          return;
        }
        if (!pathname.startsWith("/bff/")) return next();

        const cookies = req.headers.cookie ?? "";
        const mode = /(?:^|;\s*)spec16_case=(admin|auditor|editor|unavailable)(?:;|$)/.exec(cookies)?.[1];
        // No real BFF or permissions can ever be reached from this test server.
        // A missing fixture cookie returns 401, never implicit administrator.
        const session = mode === "editor" ? editor : mode === "auditor" ? auditor : admin;
        const reply = (body: unknown, status = 200) => {
          res.statusCode = status;
          res.setHeader("Content-Type", "application/json; charset=utf-8");
          res.setHeader("Cache-Control", "no-store");
          res.end(JSON.stringify(body));
        };
        if (!mode) return reply({ message: "Spec16 synthetic session not configured" }, 401);
        if (pathname === "/bff/session") return reply(session);
        if (pathname === "/bff/csrf") return reply({ token: "isolated-browser-contract-csrf" });
        if (/^\/bff\/atm\/payments\/[a-f0-9-]{36}\/access$/.test(pathname)) {
          if (req.method !== "POST") return reply({ message: "Method not allowed" }, 405);
          res.statusCode = 204;
          res.setHeader("Cache-Control", "no-store");
          res.end();
          return;
        }
        if (pathname === "/bff/dashboard") return reply(dashboard);
        if (pathname === "/bff/atm/payments") {
          if (mode === "editor") return reply({ message: "Forbidden" }, 403);
          if (mode === "unavailable") return reply({ message: "ATM payment history unavailable" }, 503);
          return reply({ source: "payment_lifecycle", payments: [payment, blocked, historical] });
        }
        if (pathname === "/bff/rule-configs") return reply({});
        if (pathname.startsWith("/bff/proposals")) return reply({ content: [] });
        if (pathname.startsWith("/bff/audit-events")) return reply({ content: [] });
        if (pathname.startsWith("/bff/evaluations")) return reply({ content: [] });
        return reply({ message: "Unexpected synthetic BFF endpoint" }, 404);
      });
    },
  };
}

export default defineConfig({
  plugins: [react(), syntheticBff()],
  server: { host: "127.0.0.1", port: 5173, strictPort: true, allowedHosts: ["bs-local.com"] },
});
