#!/usr/bin/env python3
"""Generates Grafana alert rules: docker/grafana/provisioning/alerting/alerts.yaml (JSON is valid YAML)."""
import json, pathlib

OUT = pathlib.Path(__file__).resolve().parent.parent / "docker/grafana/provisioning/alerting/alerts.yaml"

def rule(uid, title, expr, op, threshold, for_, severity, team, summary, description, runbook):
    return {
        "uid": uid, "title": title, "condition": "C", "for": for_,
        "noDataState": "OK", "execErrState": "Error",
        "labels": {"severity": severity, "team": team},
        "annotations": {"summary": summary, "description": description, "runbook": runbook},
        "data": [
            {"refId": "A", "relativeTimeRange": {"from": 600, "to": 0}, "datasourceUid": "prometheus",
             "model": {"refId": "A", "expr": expr, "instant": True, "intervalMs": 15000, "maxDataPoints": 43200}},
            {"refId": "C", "datasourceUid": "__expr__", "relativeTimeRange": {"from": 0, "to": 0},
             "model": {"refId": "C", "type": "threshold", "expression": "A",
                       "conditions": [{"evaluator": {"type": op, "params": [threshold]}}]}},
        ],
    }

RULES = [
    rule("approval-rate-low", "Approval rate under 80%",
         'sum(rate(auth_decisions_total{outcome="approved"}[2m])) / sum(rate(auth_decisions_total[2m]))',
         "lt", 0.8, "5m", "critical", "authorization",
         "Approval rate is {{ humanizePercentage $values.A.Value }}",
         "Fewer than 80% of authorizations were approved for 5 minutes. Check decline codes on the Authorization dashboard (91 = issuer problems).",
         "docs/SCENARIOS.md#1-issuer-slow"),
    rule("auth-latency-high", "p95 authorization latency over 1s",
         'histogram_quantile(0.95, sum by (le) (rate(auth_latency_seconds_bucket[2m])))',
         "gt", 1, "2m", "warning", "authorization",
         "Auth p95 latency is {{ humanizeDuration $values.A.Value }}",
         "Authorization p95 latency is above 1 second. Look at the issuer response time and DB pool waiting connections.",
         "docs/SCENARIOS.md#1-issuer-slow"),
    rule("issuer-error-rate-high", "Issuer error rate over 5%",
         'sum(rate(issuer_requests_total{outcome="error"}[2m])) / sum(rate(issuer_requests_total[2m]))',
         "gt", 0.05, "1m", "critical", "authorization",
         "Issuer error rate is {{ humanizePercentage $values.A.Value }}",
         "Calls to the card issuer are failing (timeouts, 5xx or open circuit). Payments are declined with code 91.",
         "docs/SCENARIOS.md#2-issuer-down"),
    rule("consumer-lag-high", "Kafka consumer lag over 1000",
         'sum by (consumergroup, topic) (clamp_min(kafka_consumergroup_lag, 0))',
         "gt", 1000, "2m", "warning", "platform",
         "Consumer group {{ $labels.consumergroup }} is {{ $values.A.Value }} messages behind on {{ $labels.topic }}",
         "A consumer is not keeping up. Check its logs for repeated errors and the DLQ topics.",
         "docs/SCENARIOS.md#4-ledger-consumer-crash"),
    rule("recon-exception", "Reconciliation exception found",
         'sum by (type) (increase(recon_exceptions_total[10m]))',
         "gt", 0, "0s", "critical", "settlement",
         "{{ $values.A.Value }} new {{ $labels.type }} reconciliation exceptions",
         "Reconciliation found breaks between our settlement, the bank file, the ledger or authorizations. See GET /recon/exceptions.",
         "docs/SCENARIOS.md#reconciliation-exceptions"),
    rule("dlq-message", "Message sent to a dead letter queue",
         'sum by (topic) (increase(kafka_topic_partition_current_offset{topic=~".+\\\\.dlq"}[10m]))',
         "gt", 0, "0s", "warning", "platform",
         "{{ $values.A.Value }} new messages on {{ $labels.topic }}",
         "Messages failed all retries and were parked on a dead letter topic.",
         "docs/SCENARIOS.md#4-ledger-consumer-crash"),
    rule("circuit-breaker-open", "Circuit breaker open",
         'max by (application, name) (resilience4j_circuitbreaker_state{state=~"open|forced_open"})',
         "gt", 0, "0s", "warning", "authorization",
         "Circuit breaker {{ $labels.name }} in {{ $labels.application }} is OPEN",
         "Calls to a dependency are being short-circuited.",
         "docs/SCENARIOS.md#1-issuer-slow"),
    rule("jvm-heap-high", "JVM heap above 85%",
         'sum by (application) (jvm_memory_used_bytes{area="heap"}) / sum by (application) (jvm_memory_max_bytes{area="heap"})',
         "gt", 0.85, "2m", "warning", "platform",
         "{{ $labels.application }} heap is at {{ humanizePercentage $values.A.Value }}",
         "Heap usage stays high after garbage collection. Possible memory leak.",
         "docs/SCENARIOS.md#8-fraud-memory-leak"),
    rule("db-pool-exhausted", "Database connection pool exhausted",
         'max by (application) (hikaricp_connections_pending)',
         "gt", 0, "1m", "critical", "authorization",
         "{{ $labels.application }} has {{ $values.A.Value }} requests waiting for a DB connection",
         "All connections in the pool are in use and requests are waiting. Look for leaked connections.",
         "docs/SCENARIOS.md#3-auth-db-pool-exhausted"),
]

doc = {"apiVersion": 1, "groups": [{"orgId": 1, "name": "payments", "folder": "Payments Alerts", "interval": "30s",
                                     "rules": RULES}]}
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_text("# Generated by scripts/gen_alerts.py - edit that file and re-run it.\n" + json.dumps(doc, indent=2) + "\n")
print("alerts written to", OUT)
