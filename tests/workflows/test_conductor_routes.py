#!/usr/bin/env python3
"""Static regression checks for Conductor workflow routing.

These tests validate the declared YAML graph, not execution by the Conductor runtime.
Requires PyYAML: python3 -m pip install pyyaml
Run: python3 -m unittest discover -s tests/workflows -p 'test_*.py'
"""
import pathlib
import unittest

try:
    import yaml
except ImportError:
    yaml = None

ROOT = pathlib.Path(__file__).resolve().parents[2]
FILES = [
    ".conductor/workflows/feature-dev.yaml",
    ".conductor/workflows/pr-ready.yaml",
]


@unittest.skipIf(yaml is None, "PyYAML unavailable; install it to execute workflow graph checks")
class WorkflowRoutingTests(unittest.TestCase):
    def agents(self, filename):
        with (ROOT / filename).open(encoding="utf-8") as source:
            data = yaml.safe_load(source)
        agents = {agent["name"]: agent for agent in data["agents"]}
        self.assertIn(data["workflow"]["entry_point"], agents)
        return agents

    def test_all_routes_have_valid_destinations(self):
        for filename in FILES:
            with self.subTest(filename=filename):
                agents = self.agents(filename)
                for agent in agents.values():
                    for route in agent.get("routes", []):
                        self.assertTrue(
                            route["to"] == "$end" or route["to"] in agents,
                            f"{agent['name']} routes to unknown {route['to']}",
                        )

    def test_verification_success_routes_are_guarded(self):
        required = {
            FILES[0]: ["verify_java", "reverify_java", "verify_frontend", "reverify_frontend"],
            FILES[1]: ["full_java_verify", "reverify_java_gate", "full_frontend_verify", "reverify_frontend_gate"],
        }
        for filename, names in required.items():
            agents = self.agents(filename)
            for name in names:
                with self.subTest(workflow=filename, gate=name):
                    routes = agents[name]["routes"]
                    for route in routes:
                        if route["to"] in ("final_summary", "pr_summary", "verify_frontend", "full_frontend_verify"):
                            self.assertIn("exit_code == 0", route.get("when", ""), f"unguarded success: {name}")
                    if name.startswith("reverify_"):
                        failures = [r for r in routes if r["to"] == "verification_failed"]
                        self.assertEqual(len(failures), 1)
                        self.assertIn("exit_code != 0", failures[0].get("when", ""))

    def test_pr_frontend_gates_enforce_install_audit_tests_and_build(self):
        agents = self.agents(".conductor/workflows/pr-ready.yaml")
        required = [
            "npm ci",
            "npm audit --audit-level=moderate",
            "npm test -- --run",
            "npm run build",
        ]
        scripts = []
        for name in ("full_frontend_verify", "reverify_frontend_gate"):
            script = "\\n".join(agents[name]["args"])
            with self.subTest(gate=name):
                self.assertIn("set -e", script)
                positions = [script.find(command) for command in required]
                self.assertTrue(all(position >= 0 for position in positions))
                self.assertEqual(positions, sorted(positions))
            scripts.append(script)
        self.assertEqual(scripts[0], scripts[1])

    def test_failure_terminal_exits_nonzero(self):
        for filename in FILES:
            with self.subTest(filename=filename):
                failure = self.agents(filename)["verification_failed"]
                script = "\n".join(failure["args"])
                self.assertIn("exit 1", script)
                self.assertEqual(failure["routes"], [{"to": "$end"}])

    def test_baseline_writers_validate_before_replace(self):
        for filename in (
            ".conductor/workflows/generate-baseline.yaml",
            ".conductor/workflows/backfill-specs.yaml",
        ):
            with self.subTest(filename=filename):
                agents = self.agents(filename)
                writer = agents["save_and_verify_baseline"] if "generate-" in filename else agents["write_spec_file"]
                script = "\\n".join(writer["args"])
                self.assertIn("sys.exit(1)", script)
                self.assertIn("os.replace(tmp,", script)
                self.assertLess(script.index("sys.exit(1)"), script.index("os.replace(tmp,"))

    def test_backfill_requires_explicit_overwrite(self):
        agents = self.agents(".conductor/workflows/backfill-specs.yaml")
        writer = agents["write_spec_file"]
        script = "\\n".join(writer["args"])
        self.assertIn("overwrite_existing", script)
        self.assertIn("os.path.exists(out_path) and not overwrite", script)

    def test_missing_spec_routes_to_failure(self):
        agents = self.agents(FILES[0])
        routes = agents["load_spec"]["routes"]
        self.assertIn({"to": "verification_failed", "when": "exit_code != 0"}, routes)


if __name__ == "__main__":
    unittest.main()
