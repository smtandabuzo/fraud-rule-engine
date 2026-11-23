#!/usr/bin/env python3
"""Spec 13 CI-only live Prometheus/Grafana acceptance.

Read-only verification: never handles API keys, card fields or full HTTP payloads.
Only bounded metric names, outcomes and dashboard metadata are printed.
"""
import base64
import json
import math
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

PROM = "http://127.0.0.1:9090"
GRAFANA = "http://127.0.0.1:3000"
VERDICTS = ("APPROVED", "BLOCKED")
ALLOWED_METRIC_LABELS = {"__name__", "job", "instance", "application", "verdict", "le"}


def read_json(url, *, grafana=False):
    headers = {"Accept": "application/json"}
    if grafana:
        password = os.environ["GRAFANA_PASSWORD"]
        headers["Authorization"] = "Basic " + base64.b64encode(("admin:" + password).encode()).decode()
    with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=10) as response:
        return json.load(response)


def prom_query(expr, *, through_grafana=False):
    encoded = urllib.parse.urlencode({"query": expr})
    url = (GRAFANA + "/api/datasources/proxy/uid/prometheus/api/v1/query?" + encoded
           if through_grafana else PROM + "/api/v1/query?" + encoded)
    data = read_json(url, grafana=through_grafana)
    assert data.get("status") == "success", f"Prometheus query unsuccessful: {expr}"
    return data["data"]["result"]


def count(verdict):
    rows = prom_query('atm_fraud_preflight_total{job="fraud-service",verdict="' + verdict + '"}')
    return sum(float(row["value"][1]) for row in rows)


def metric_names():
    rows = prom_query('{__name__=~"atm_fraud_preflight.*",job="fraud-service"}')
    return rows


def await_condition(label, predicate, timeout=100):
    end = time.monotonic() + timeout
    while time.monotonic() < end:
        try:
            if predicate():
                print("PASS " + label, flush=True)
                return
        except (OSError, KeyError, ValueError, AssertionError, urllib.error.HTTPError):
            pass
        time.sleep(3)
    raise AssertionError("FAIL: " + label)


def verify_baseline():
    await_condition("MON-004 Prometheus scraping fraud-service", lambda:
                    any(float(row["value"][1]) == 1.0
                        for row in prom_query('up{job="fraud-service"}')))
    for verdict in VERDICTS:
        print(f"BASELINE {verdict}={count(verdict)}")


def verify_after(baseline):
    for verdict in VERDICTS:
        await_condition("MON-006 preflight counter increment " + verdict,
                        lambda v=verdict: count(v) > baseline[v])
    await_condition("MON-006 histogram observed",
                    lambda: bool(prom_query('atm_fraud_preflight_duration_seconds_count{job="fraud-service"}'))
                    and float(prom_query('atm_fraud_preflight_duration_seconds_count{job="fraud-service"}')[0]["value"][1]) >= 2)
    await_condition("MON-004 HTTP histogram exported",
                    lambda: bool(prom_query('http_server_requests_seconds_bucket{job="fraud-service"}')))
    rows = metric_names()
    assert rows, "MON-002 no ATM preflight metrics"
    for row in rows:
        for label, value in row["metric"].items():
            assert label in ALLOWED_METRIC_LABELS, f"MON-002 unexpected preflight label name: {label}"
            assert "SYN" not in value and "ATM00001" not in value, "MON-002 payment identifier leaked"
    print("PASS MON-002 only bounded metric label keys and values", flush=True)


def verify_grafana():
    health = read_json(GRAFANA + "/api/health")
    assert health.get("database") == "ok", "MON-005 Grafana unhealthy"
    dashboard = read_json(GRAFANA + "/api/dashboards/uid/fraud-engine", grafana=True)["dashboard"]
    panels = {p["title"]: p for p in dashboard["panels"]}
    for title, metric in (
        ("ATM Fraud Preflight — Verdict Rate (not ISO outcome)", "atm_fraud_preflight_total"),
        ("ATM Fraud Preflight — Latency p50/p95/p99 (ms)", "atm_fraud_preflight_duration_seconds_bucket"),
    ):
        assert title in panels, f"MON-005 Grafana panel absent: {title}"
        assert all(metric in t["expr"] for t in panels[title]["targets"]), "MON-005 incorrect panel query"
    for verdict in VERDICTS:
        rows = prom_query('atm_fraud_preflight_total{job="fraud-service",verdict="' + verdict + '"}',
                          through_grafana=True)
        assert rows and float(rows[0]["value"][1]) > 0, f"MON-005 Grafana Prometheus proxy empty: {verdict}"
    # Use expressions from the provisioned dashboard, not a second hardcoded
    # interpretation. Rate/quantile panels require at least two scrape samples.
    rate_expression = panels["ATM Fraud Preflight — Verdict Rate (not ISO outcome)"]["targets"][0]["expr"]
    latency_expression = next(
        target["expr"] for target in panels["ATM Fraud Preflight — Latency p50/p95/p99 (ms)"]["targets"]
        if target["legendFormat"] == "p95"
    )
    def populated_positive(expression):
        rows = prom_query(expression, through_grafana=True)
        return any(math.isfinite(float(row["value"][1])) and float(row["value"][1]) > 0
                   for row in rows)
    await_condition("MON-005 Grafana preflight verdict-rate panel produces nonzero live series",
                    lambda: populated_positive(rate_expression))
    await_condition("MON-005 Grafana preflight p95 latency panel produces finite positive live series",
                    lambda: populated_positive(latency_expression))
    print("PASS MON-005 Grafana dashboard provisioned and both panel expressions return live data", flush=True)


if __name__ == "__main__":
    step = sys.argv[1] if len(sys.argv) > 1 else ""
    if step == "baseline":
        verify_baseline()
    elif step == "after":
        baseline = {verdict: float(os.environ["MON_BASELINE_" + verdict]) for verdict in VERDICTS}
        verify_after(baseline)
        verify_grafana()
    elif step == "value":
        print(count(sys.argv[2]))
    else:
        raise SystemExit("Usage: spec13-monitoring-acceptance.py baseline|after|value APPROVED|BLOCKED")
