"""Spec 15 deterministic safety, fixture and CSV evaluator tests."""
import csv
from datetime import datetime, timezone
from atm_locustfile import occurred_at, synthetic_payload
from pathlib import Path
import tempfile
import unittest

from atm_safety import validate_isolated_target
from spec15_evaluate import evaluate
from spec15_resource_check import verify_resource_samples
from spec15_gateway_diagnostics import parse_gateway_metrics
from spec15_live_comparison import extract_breaker_metrics, sanitized_events, classify_exception
from spec15_latency_samples import parse_series, build_row, FIELDS
from spec15_latency_report import summarize, paired_latency_distribution

VALID = {"CI": "true", "GITHUB_ACTIONS": "true", "SPEC15_DISPOSABLE_TARGET": "true",
         "API_KEY_PAYMENT_GATEWAY": "nonsecret-unit-fixture"}


class SafetyTests(unittest.TestCase):
    def test_allows_disposable_ci_loopback_only(self):
        validate_isolated_target("http://127.0.0.1:8080", VALID)

    def test_refuses_retained_machine_and_nonloopback_hosts(self):
        for values in ({"CI": "false", **{k:v for k,v in VALID.items() if k != "CI"}},
                       {k:v for k,v in VALID.items() if k != "GITHUB_ACTIONS"},
                       {k:v for k,v in VALID.items() if k != "SPEC15_DISPOSABLE_TARGET"},
                       {k:v for k,v in VALID.items() if k != "API_KEY_PAYMENT_GATEWAY"}):
            with self.assertRaises(ValueError):
                validate_isolated_target("http://127.0.0.1:8080", values)
        for host in ("http://localhost:5432", "https://127.0.0.1:8080",
                     "http://fraud-service:8080", "http://127.0.0.1:8080/api",
                     "http://user:pass@127.0.0.1:8080", "http://10.89.0.15:8080"):
            with self.subTest(host=host), self.assertRaises(ValueError):
                validate_isolated_target(host, VALID)


class SyntheticFixtureTests(unittest.TestCase):
    def test_fixture_is_past_midday_sast_and_contains_no_iso_card_fields(self):
        body = synthetic_payload("ZA")
        self.assertEqual(body["terminalCountryCode"], "ZA")
        self.assertEqual(body["amountMinor"], 10000)
        self.assertEqual(body["accountId"], "spec15-synthetic-account")
        self.assertEqual(body["customerId"], "spec15-synthetic-customer")
        self.assertNotIn("pan", body)
        self.assertNotIn("rrn", body)
        assert datetime.fromisoformat(body["occurredAt"]) < datetime.now(timezone.utc)

    def test_blocked_fixture_changes_only_country(self):
        a = synthetic_payload("ZA")
        b = synthetic_payload("NG")
        self.assertEqual(set(a), set(b))
        self.assertEqual(b["terminalCountryCode"], "NG")
        self.assertEqual(a["terminalCountryCode"], "ZA")


class EvaluationTests(unittest.TestCase):
    def write_csv(self, directory, requests=800, failures=0, rps=8.1, p95=320, p99=610):
        p = Path(directory) / "benchmark_stats.csv"
        with p.open("w", newline="") as f:
            writer = csv.DictWriter(f, fieldnames=["Type", "Name", "Request Count",
                    "Failure Count", "Requests/s", "95%", "99%"])
            writer.writeheader()
            approved = requests * 4 // 5
            blocked = requests - approved
            for label, amount in (
                ("ATM preflight [synthetic ZA APPROVED]", approved),
                ("ATM preflight [synthetic NG BLOCKED]", blocked),
            ):
                writer.writerow({"Type": "POST", "Name": label,
                                 "Request Count": amount, "Failure Count": 0,
                                 "Requests/s": rps, "95%": p95, "99%": p99})
            writer.writerow({"Type": "", "Name": "Aggregated", "Request Count": requests,
                             "Failure Count": failures, "Requests/s": rps,
                             "95%": p95, "99%": p99})
        return p

    def check(self, path):
        return evaluate(path, min_requests=200, min_rps=5,
                        max_p95=750, max_p99=1500, max_failure_percent=1)

    def test_passes_bounded_synthetic_baseline(self):
        with tempfile.TemporaryDirectory() as d:
            ok, result = self.check(self.write_csv(d))
            self.assertTrue(ok)
            self.assertIn("PASS ATM-PREFLIGHT", result)

    def test_fails_latency_errors_or_rate(self):
        with tempfile.TemporaryDirectory() as d:
            for kwargs in ({"failures": 20}, {"p95": 950}, {"p99": 2000},
                           {"rps": 2}, {"requests": 10}, {"p95": float("nan")}, {"p99": float("inf")}):
                with self.subTest(kwargs=kwargs):
                    ok, _ = self.check(self.write_csv(d, **kwargs))
                    self.assertFalse(ok)

    def test_never_treats_missing_or_zero_results_as_pass(self):
        with tempfile.TemporaryDirectory() as d:
            ok, _ = self.check(self.write_csv(d, requests=0))
            self.assertFalse(ok)


class ResourceEvidenceTests(unittest.TestCase):
    def test_requires_scrape_heap_cpu_and_both_verdict_increments(self):
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "resources.csv"
            fields = ["utc_time", "fraud_service_up", "process_cpu_fraction",
                      "jvm_heap_bytes", "hikari_active", "hikari_pending",
                      "preflight_approved_total", "preflight_blocked_total"]
            with path.open("w", newline="") as stream:
                writer = csv.DictWriter(stream, fieldnames=fields)
                writer.writeheader()
                for i in range(6):
                    writer.writerow({
                        "utc_time": f"synthetic-{i}",
                        "fraud_service_up": 1,
                        "process_cpu_fraction": 0.2,
                        "jvm_heap_bytes": 50000000 + i,
                        "hikari_active": 0,
                        "hikari_pending": 0,
                        "preflight_approved_total": i * 8,
                        "preflight_blocked_total": i * 2,
                    })
            ok, _ = verify_resource_samples(path)
            self.assertTrue(ok)
            rows = list(csv.DictReader(path.open()))
            rows[-1]["fraud_service_up"] = "0"
            with path.open("w", newline="") as stream:
                writer = csv.DictWriter(stream, fieldnames=fields)
                writer.writeheader()
                writer.writerows(rows)
            ok, _ = verify_resource_samples(path)
            self.assertFalse(ok)


class GatewayDiagnosticsTests(unittest.TestCase):
    def test_whitelisted_metrics_only_never_export_sensitive_labels(self):
        marker = "syntheticSensitiveAccount159753"
        lines = [
            '# HELP resilience4j_circuitbreaker_state state',
            'resilience4j_circuitbreaker_state{name="fraud-service",state="open",client="' + marker + '"} 1.0',
            'resilience4j_circuitbreaker_state{name="fraud-service",state="closed"} 0.0',
            'resilience4j_circuitbreaker_state{name="other-route",state="open"} 1.0',
            'http_server_requests_seconds_count{uri="/api/' + marker + '",status="503"} 943.0',
            'http_server_requests_seconds_count{uri="/api/' + marker + '",status="200"} 237.0',
            'http_server_requests_seconds_count{uri="/api/' + marker + '",status="418"} 8.0',
            'untrusted_raw_data{customer="' + marker + '"} 420.0',
        ]
        values = parse_gateway_metrics(lines)
        self.assertEqual(values["resilience4j_circuitbreaker_state__state_open"], 1.0)
        self.assertEqual(values["http_server_requests_seconds_count__status_503"], 943.0)
        self.assertNotIn(marker, str(values))
        self.assertNotIn("418", str(values))
        self.assertNotIn("untrusted_raw_data", str(values))

    def test_metrics_missing_never_invent_circuit_breaker_state(self):
        self.assertEqual(parse_gateway_metrics(['# no matching metrics']), {})


class TransitionAndComparisonDiagnosticsTests(unittest.TestCase):
    def test_breaker_metrics_reveal_state_and_failed_vs_not_permitted_counts(self):
        exposition = (
            'resilience4j_circuitbreaker_state{name="fraud-service",state="closed"} 0.0\n'
            'resilience4j_circuitbreaker_state{name="fraud-service",state="open"} 1.0\n'
            'resilience4j_circuitbreaker_failure_rate{name="fraud-service"} 60.0\n'
            'resilience4j_circuitbreaker_calls_seconds_count{name="fraud-service",kind="failed"} 6.0\n'
            'resilience4j_circuitbreaker_calls_seconds_count{name="fraud-service",kind="not_permitted"} 400.0\n'
            'resilience4j_circuitbreaker_state{name="other-route",state="closed"} 1.0\n'
        )
        observed = extract_breaker_metrics(exposition)
        self.assertEqual(observed["state"], "OPEN")
        self.assertEqual(observed["failure_rate"], 60.0)
        self.assertEqual(observed["counts"]["failed"], 6)
        self.assertEqual(observed["counts"]["not_permitted"], 400)

    def test_event_export_keeps_only_classification_and_timestamp(self):
        sentinel = "SENSITIVE_CUSTOMER_CARD_MARKER"
        raw = {"circuitBreakerEvents": [
            {"circuitBreakerName": "fraud-service",
             "creationTime": "2026-11-24T12:00:01.000Z",
             "type": "STATE_TRANSITION", "stateTransition": "CLOSED_TO_OPEN"},
            {"circuitBreakerName": "fraud-service",
             "creationTime": "2026-11-24T12:00:02.000Z",
             "type": "ERROR", "throwable": "java.net.ConnectException: " + sentinel},
            {"circuitBreakerName": "unrelated",
             "type": "ERROR", "throwable": sentinel},
        ]}
        classified = sanitized_events(raw)
        self.assertEqual(len(classified), 2)
        self.assertEqual(classified[0]["from"], "CLOSED")
        self.assertEqual(classified[0]["to"], "OPEN")
        self.assertIn("2026-11-24", classified[0]["timestamp"])
        self.assertEqual(classified[1]["failure_class"], "connection")
        self.assertNotIn(sentinel, str(classified))
        self.assertEqual(sanitized_events({}), [])

    def test_transport_error_classification_does_not_emit_exception_message(self):
        self.assertEqual(classify_exception(TimeoutError("synthetic-secret")), "timeout")
        self.assertEqual(classify_exception(ConnectionRefusedError("synthetic-secret")),
                         "connection_error")


class LatencyAttributionTests(unittest.TestCase):
    def test_prometheus_exposition_strips_unknown_labels_and_filters_non_fixture_routes(self):
        secret = "CUSTOMER_SENSITIVE_SENTINEL"
        input_text = (
            'process_cpu_usage{customer="' + secret + '"} 0.62\n'
            'jvm_memory_used_bytes{area="heap",customer="' + secret + '"} 104857600\n'
            'jvm_memory_used_bytes{area="nonheap"} 10485760\n'
            'http_server_requests_seconds_count{uri="/actuator/health",status="200"} 999\n'
            'http_server_requests_seconds_count{uri="/api/v2/atm/assessments",status="200"} 100\n'
            'http_server_requests_seconds_sum{uri="/api/v2/atm/assessments",status="200"} 31.5\n'
            'atm_fraud_preflight_duration_seconds_count{verdict="APPROVED"} 80\n'
            'atm_fraud_preflight_duration_seconds_count{verdict="BLOCKED"} 20\n'
            'atm_fraud_preflight_duration_seconds_sum{verdict="APPROVED"} 20\n'
            'atm_fraud_preflight_duration_seconds_sum{verdict="BLOCKED"} 4\n'
            'untrusted_customer_id{account="' + secret + '"} 900\n'
        )
        parsed = parse_series(input_text)
        self.assertEqual(parsed["http_server_requests_seconds_count"], 100)
        self.assertEqual(parsed["atm_fraud_preflight_duration_seconds_count"], 100)
        self.assertEqual(parsed["atm_fraud_preflight_duration_seconds_sum"], 24)
        self.assertEqual(parsed["jvm_memory_used_bytes"], 104857600)
        histogram = parse_series(
            'atm_fraud_preflight_duration_seconds_count{verdict="APPROVED"} 20\\n'
            'atm_fraud_preflight_duration_seconds_bucket{verdict="APPROVED",le="0.2"} 10\\n'
            'atm_fraud_preflight_duration_seconds_bucket{verdict="APPROVED",le="0.5"} 20\\n'
        )
        self.assertEqual(histogram["atm_fraud_preflight_duration_seconds_bucket_p95_bound_seconds"], .5)
        self.assertNotIn(secret, str(parsed))
        row = build_row(parsed, parsed, True, True, "steady_10_user",
                        "2026-11-24T12:00:00Z")
        self.assertEqual(set(row), set(FIELDS))
        self.assertEqual(row["gateway_process_cpu_fraction"], .62)
        self.assertNotIn(secret, str(row))

    def test_latency_deltas_and_resource_peaks_never_fake_missing_metrics(self):
        before = {"gateway_http_count": "40", "gateway_http_sum_seconds": "15",
                  "fraud_http_count": "40", "fraud_http_sum_seconds": "9",
                  "fraud_preflight_count": "40", "fraud_preflight_sum_seconds": "7",
                  "gateway_process_cpu_fraction": "0.2", "gateway_netty_pending": ""}
        after = {"gateway_http_count": "80", "gateway_http_sum_seconds": "27",
                 "fraud_http_count": "80", "fraud_http_sum_seconds": "17",
                 "fraud_preflight_count": "80", "fraud_preflight_sum_seconds": "12",
                 "gateway_process_cpu_fraction": "0.8", "gateway_netty_pending": ""}
        result = summarize([before, after])
        self.assertEqual(result["gateway_http"]["mean_server_ms"], 300)
        self.assertEqual(result["fraud_rule_evaluation"]["mean_server_ms"], 125)
        self.assertEqual(result["gateway_process_cpu_fraction"]["peak"], .8)
        self.assertEqual(result["gateway_netty_pending"]["status"], "NOT_MEASURED")
        self.assertIn("not", result["warning"].lower())

    def test_paired_latency_distributions_require_both_correct_http_200_results(self):
        rows = [
            {"gateway_status": "200", "direct_status": "200",
             "gateway_outcome": "contract_ok", "direct_outcome": "contract_ok",
             "gateway_ms": "650", "direct_ms": "180"},
            {"gateway_status": "200", "direct_status": "200",
             "gateway_outcome": "contract_ok", "direct_outcome": "contract_ok",
             "gateway_ms": "900", "direct_ms": "210"},
            {"gateway_status": "503", "direct_status": "200",
             "gateway_outcome": "http_5xx", "direct_outcome": "contract_ok",
             "gateway_ms": "5", "direct_ms": "220"},
        ]
        report = paired_latency_distribution(rows)
        self.assertEqual(report["successful_pairs"], 2)
        self.assertEqual(report["gateway_p95_ms"], 900)
        self.assertEqual(report["direct_p95_ms"], 210)
        self.assertEqual(report["paired_elapsed_delta_p50_ms"], 470)
        self.assertEqual(paired_latency_distribution(rows[-1:])["status"], "NOT_MEASURED")

    def test_missing_samples_cannot_claim_gateway_or_fraud_latency(self):
        result = summarize([{}, {}])
        self.assertEqual(result["gateway_http"]["status"], "NOT_MEASURED")
        self.assertEqual(result["fraud_rule_evaluation"]["status"], "NOT_MEASURED")
        self.assertEqual(result["fraud_preflight_p95_estimate_ms"]["status"], "NOT_MEASURED")


if __name__ == "__main__":
    unittest.main()
