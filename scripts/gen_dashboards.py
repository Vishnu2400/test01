#!/usr/bin/env python3
"""Generates the Grafana dashboards in docker/grafana/dashboards. Run: python3 scripts/gen_dashboards.py"""
import json, pathlib

OUT = pathlib.Path(__file__).resolve().parent.parent / "docker/grafana/dashboards"
PROM = {"type": "prometheus", "uid": "prometheus"}
LOKI = {"type": "loki", "uid": "loki"}


class Board:
    def __init__(self, uid, title, tags):
        self.uid, self.title, self.tags = uid, title, tags
        self.panels, self.x, self.y, self.row_h, self.next_id = [], 0, 0, 0, 1

    def _place(self, w, h):
        if self.x + w > 24:
            self.x, self.y, self.row_h = 0, self.y + self.row_h, 0
        pos = {"x": self.x, "y": self.y, "w": w, "h": h}
        self.x += w
        self.row_h = max(self.row_h, h)
        return pos

    def _add(self, panel, w, h):
        panel["id"] = self.next_id
        panel["gridPos"] = self._place(w, h)
        self.next_id += 1
        self.panels.append(panel)

    def row(self, title):
        self.x, self.y, self.row_h = 0, self.y + self.row_h, 0
        self._add({"type": "row", "title": title, "collapsed": False, "panels": []}, 24, 1)
        self.x, self.y, self.row_h = 0, self.y + 1, 0

    def ts(self, title, targets, unit="short", w=12, h=8, desc="", stack=False, thresholds=None, minv=None, maxv=None):
        defaults = {"unit": unit, "custom": {"lineWidth": 2, "fillOpacity": 15 if stack else 8,
                                             "stacking": {"mode": "normal" if stack else "none"},
                                             "showPoints": "never"}}
        if minv is not None:
            defaults["min"] = minv
        if maxv is not None:
            defaults["max"] = maxv
        if thresholds:
            defaults["thresholds"] = {"mode": "absolute", "steps": thresholds}
            defaults["custom"]["thresholdsStyle"] = {"mode": "line+area"}
        self._add({"type": "timeseries", "title": title, "description": desc, "datasource": PROM,
                   "fieldConfig": {"defaults": defaults, "overrides": []},
                   "options": {"legend": {"displayMode": "table", "placement": "right", "calcs": ["lastNotNull", "max"]},
                               "tooltip": {"mode": "multi", "sort": "desc"}},
                   "targets": [{"refId": chr(65 + i), "expr": e, "legendFormat": l, "datasource": PROM}
                               for i, (e, l) in enumerate(targets)]}, w, h)

    def stat(self, title, expr, unit="short", w=4, h=4, steps=None, desc="", decimals=None, legend=""):
        defaults = {"unit": unit, "thresholds": {"mode": "absolute",
                                                 "steps": steps or [{"color": "green", "value": None}]}}
        if decimals is not None:
            defaults["decimals"] = decimals
        self._add({"type": "stat", "title": title, "description": desc, "datasource": PROM,
                   "fieldConfig": {"defaults": defaults, "overrides": []},
                   "options": {"colorMode": "background", "graphMode": "area", "reduceOptions":
                               {"calcs": ["lastNotNull"], "fields": "", "values": False}, "textMode": "auto"},
                   "targets": [{"refId": "A", "expr": expr, "legendFormat": legend, "datasource": PROM}]}, w, h)

    def table(self, title, expr, w=12, h=8, desc=""):
        self._add({"type": "table", "title": title, "description": desc, "datasource": PROM,
                   "fieldConfig": {"defaults": {}, "overrides": []},
                   "options": {"showHeader": True},
                   "transformations": [{"id": "labelsToFields", "options": {"mode": "columns"}},
                                       {"id": "merge", "options": {}}],
                   "targets": [{"refId": "A", "expr": expr, "instant": True, "format": "table", "datasource": PROM}]},
                  w, h)

    def logs(self, title, expr, w=24, h=10):
        self._add({"type": "logs", "title": title, "datasource": LOKI,
                   "options": {"showTime": True, "wrapLogMessage": True, "sortOrder": "Descending",
                               "enableLogDetails": True, "prettifyLogMessage": False},
                   "targets": [{"refId": "A", "expr": expr, "datasource": LOKI}]}, w, h)

    def write(self, variables=()):
        dash = {"uid": self.uid, "title": self.title, "tags": self.tags, "timezone": "browser", "editable": True,
                "schemaVersion": 39, "version": 1, "refresh": "10s", "time": {"from": "now-30m", "to": "now"},
                "templating": {"list": list(variables)}, "annotations": {"list": [
                    {"name": "Failure flags", "datasource": PROM, "enable": True, "iconColor": "red",
                     "expr": "changes(feature_flag[1m]) > 0", "step": "30s", "titleFormat": "Flag {{flag}} changed",
                     "textFormat": "{{application}}"}]},
                "links": [{"title": "Payments dashboards", "type": "dashboards", "tags": ["payments"], "asDropdown": True}],
                "panels": self.panels}
        OUT.mkdir(parents=True, exist_ok=True)
        (OUT / f"{self.uid}.json").write_text(json.dumps(dash, indent=2))


GREEN, YELLOW, RED = "green", "yellow", "red"
APPROVAL = 'sum(rate(auth_decisions_total{outcome="approved"}[2m])) / sum(rate(auth_decisions_total[2m]))'
P95_AUTH = 'histogram_quantile(0.95, sum by (le) (rate(auth_latency_seconds_bucket[2m])))'
ISSUER_ERR = 'sum(rate(issuer_requests_total{outcome="error"}[2m])) / sum(rate(issuer_requests_total[2m]))'
SERVICE_VAR = {"name": "service", "label": "Service", "type": "query", "datasource": PROM,
               "query": {"query": "label_values(jvm_info, application)", "refId": "A"},
               "definition": "label_values(jvm_info, application)", "includeAll": True, "multi": True,
               "current": {"text": "All", "value": "$__all"}, "refresh": 2}

# ---------------------------------------------------------------------------------------------- overview
b = Board("payments-overview", "Payments overview", ["payments"])
b.row("Health at a glance")
b.stat("Payments / sec", 'sum(rate(payments_total{status=~"AUTHORIZED|DECLINED|FAILED"}[1m]))', "reqps", decimals=1)
b.stat("Approval rate", APPROVAL, "percentunit", steps=[{"color": RED, "value": None}, {"color": YELLOW, "value": 0.8},
                                                         {"color": GREEN, "value": 0.85}], decimals=1)
b.stat("Auth p95 latency", P95_AUTH, "s", steps=[{"color": GREEN, "value": None}, {"color": YELLOW, "value": 0.5},
                                                 {"color": RED, "value": 1}], decimals=2)
b.stat("Issuer error rate", ISSUER_ERR, "percentunit", steps=[{"color": GREEN, "value": None},
                                                              {"color": RED, "value": 0.05}], decimals=1)
b.stat("Open recon exceptions", 'sum(recon_open_exceptions)', steps=[{"color": GREEN, "value": None},
                                                                     {"color": RED, "value": 1}])
b.stat("Failure flags ON", 'sum(feature_flag) or vector(0)', steps=[{"color": GREEN, "value": None},
                                                                    {"color": RED, "value": 1}])
b.row("Payment flow")
b.ts("Payments by status (per second)", [('sum by (status) (rate(payments_total[1m]))', "{{status}}")], "reqps", stack=True)
b.ts("Authorization decisions by response code", [('sum by (response_code) (rate(auth_decisions_total[1m]))', "{{response_code}}")],
     "reqps", stack=True, desc="00 approved, 05 do not honor, 14 invalid card, 51 insufficient funds, 54 expired, 59 fraud, 91 issuer unavailable")
b.ts("Gateway requests by HTTP status", [('sum by (status) (rate(http_server_requests_seconds_count{application="payment-service", uri="/payments"}[1m]))', "{{status}}")],
     "reqps", stack=True)
b.ts("Approval rate", [(APPROVAL, "approval rate"), ('avg(auth_approval_rate)', "auth_approval_rate gauge (60s window)")],
     "percentunit", minv=0, maxv=1, thresholds=[{"color": "transparent", "value": None}, {"color": RED, "value": 0}, {"color": "transparent", "value": 0.8}])
b.row("Services")
b.ts("HTTP error rate (5xx) by service", [('sum by (application) (rate(http_server_requests_seconds_count{status=~"5.."}[1m]))', "{{application}}")], "reqps")
b.ts("HTTP p95 latency by service", [('histogram_quantile(0.95, sum by (application, le) (rate(http_server_requests_seconds_bucket{uri!~"/actuator.*"}[2m])))', "{{application}}")], "s")
b.table("Failure flags currently ON", 'feature_flag == 1', desc="Flip these with the simulator: POST /sim/scenario/{name}")
b.ts("Kafka consumer lag by group", [('sum by (consumergroup) (clamp_min(kafka_consumergroup_lag, 0))', "{{consumergroup}}")], "short")
b.logs("Errors and warnings (all services)", '{service=~".+-service|api-gateway|payment-simulator|mock-issuer", level=~"ERROR|WARN"}')
b.write()

# ---------------------------------------------------------------------------------------------- authorization
b = Board("authorization", "Authorization", ["payments", "authorization"])
b.row("Decisions")
b.stat("Approval rate (2m)", APPROVAL, "percentunit", steps=[{"color": RED, "value": None}, {"color": YELLOW, "value": 0.8},
                                                              {"color": GREEN, "value": 0.85}], decimals=1)
b.stat("Auth / sec", 'sum(rate(auth_decisions_total[1m]))', "reqps", decimals=1)
b.stat("p95 latency", P95_AUTH, "s", decimals=2, steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 1}])
b.stat("Issuer circuit", 'max(resilience4j_circuitbreaker_state{application="authorization-service", name="issuer", state=~"open|half_open|forced_open"}) or vector(0)',
       steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 1}], desc="1 = OPEN or HALF_OPEN")
b.stat("Open holds", 'sum(auth_open_holds)', desc="Holds still PENDING or ACTIVE. Rising fast = hold leak (scenario 7)")
b.stat("DB connections waiting", 'sum(hikaricp_connections_pending{application="authorization-service"})',
       steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 1}])
b.ts("Decisions by response code", [('sum by (response_code) (rate(auth_decisions_total[1m]))', "{{response_code}}")], "reqps", stack=True)
b.ts("Approval rate", [(APPROVAL, "approval rate")], "percentunit", minv=0, maxv=1)
b.row("Latency and dependencies")
b.ts("Authorization latency", [('histogram_quantile(0.50, sum by (le) (rate(auth_latency_seconds_bucket[2m])))', "p50"),
                               (P95_AUTH, "p95"),
                               ('histogram_quantile(0.99, sum by (le) (rate(auth_latency_seconds_bucket[2m])))', "p99")], "s",
     thresholds=[{"color": "transparent", "value": None}, {"color": RED, "value": 1}])
b.ts("Issuer errors by reason", [('sum by (reason) (rate(issuer_errors_total[1m]))', "{{reason}}")], "reqps", stack=True)
b.ts("Issuer error rate", [(ISSUER_ERR, "error rate")], "percentunit", minv=0,
     thresholds=[{"color": "transparent", "value": None}, {"color": RED, "value": 0.05}])
b.ts("Circuit breaker open (1 = open or half-open)", [('max by (name) (resilience4j_circuitbreaker_state{application=~"authorization-service|payment-service", state=~"open|half_open|forced_open"})', "{{name}}")],
     "short", minv=0, maxv=1, desc="issuer and fraud breakers live in authorization-service, the authorization breaker in payment-service")
b.ts("Fraud decisions", [('sum by (decision) (rate(fraud_decisions_total[1m]))', "{{decision}}")], "reqps", stack=True)
b.ts("Auth DB connection pool", [('sum by (state) (label_replace(hikaricp_connections_active{application="authorization-service"}, "state", "active", "", ""))', "active"),
                                 ('sum(hikaricp_connections_pending{application="authorization-service"})', "waiting"),
                                 ('sum(hikaricp_connections_max{application="authorization-service"})', "max")], "short")
b.ts("Open authorization holds", [('sum(auth_open_holds)', "open holds")], "short")
b.ts("Issuer response time (server side)", [('histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{application="mock-issuer", uri="/issuer/authorize"}[2m])))', "issuer p95")], "s")
b.logs("Authorization logs", '{service="authorization-service"}')
b.write()

# ---------------------------------------------------------------------------------------------- kafka
b = Board("kafka", "Kafka", ["payments", "kafka"])
b.stat("Total consumer lag", 'sum(clamp_min(kafka_consumergroup_lag, 0))', steps=[{"color": GREEN, "value": None}, {"color": YELLOW, "value": 100},
                                                                   {"color": RED, "value": 1000}], w=6)
b.stat("DLQ messages (1h)", 'sum(increase(kafka_topic_partition_current_offset{topic=~".+\\\\.dlq"}[1h]))',
       steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 1}], w=6, decimals=0)
b.stat("Outbox events waiting", 'sum(outbox_pending_events)', steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 100}], w=6)
b.stat("Webhooks dead-lettered (1h)", 'sum(increase(webhook_deliveries_total{outcome="dead_lettered"}[1h])) or vector(0)',
       steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 1}], w=6, decimals=0)
b.ts("Consumer lag by group and topic", [('sum by (consumergroup, topic) (clamp_min(kafka_consumergroup_lag, 0))', "{{consumergroup}} / {{topic}}")], "short",
     thresholds=[{"color": "transparent", "value": None}, {"color": RED, "value": 1000}])
b.ts("Messages in per topic", [('sum by (topic) (rate(kafka_topic_partition_current_offset{topic!~"__.*"}[1m]))', "{{topic}}")], "short")
b.ts("Dead letter topics (total messages)", [('sum by (topic) (kafka_topic_partition_current_offset{topic=~".+\\\\.dlq"})', "{{topic}}")], "short")
b.ts("Messages sent to DLQ by services", [('sum by (application, topic) (increase(kafka_dlq_messages_total[1m]))', "{{application}} -> {{topic}}")], "short")
b.ts("Webhook deliveries", [('sum by (outcome) (rate(webhook_deliveries_total[1m]))', "{{outcome}}")], "reqps", stack=True)
b.ts("Ledger journals booked", [('sum by (entry_type) (rate(ledger_journals_total[1m]))', "{{entry_type}}")], "reqps", stack=True)
b.logs("DLQ and consumer errors", '{service=~"ledger-service|notification-service|settlement-service|payment-service"} |~ "dlq|DLT|Sending message|gave up"')
b.write()

# ---------------------------------------------------------------------------------------------- settlement and recon
b = Board("settlement-recon", "Settlement and Reconciliation", ["payments", "settlement", "recon"])
b.stat("Last batch net payout", 'max(settlement_last_batch_net_amount)', "currencyUSD", w=6, decimals=2)
b.stat("Batches (24h)", 'sum(increase(settlement_batches_total[24h]))', w=6, decimals=0)
b.stat("Open recon exceptions", 'sum(recon_open_exceptions)', steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 1}], w=6)
b.stat("New exceptions (1h)", 'sum(increase(recon_exceptions_total[1h]))', steps=[{"color": GREEN, "value": None}, {"color": RED, "value": 1}], w=6, decimals=0)
b.ts("Recon exceptions by type", [('sum by (type) (increase(recon_exceptions_total[5m]))', "{{type}}")], "short", stack=True,
     desc="MISSING_IN_BANK, MISSING_IN_OURS, AMOUNT_MISMATCH, DUPLICATE, MISSING_LEDGER_ENTRY, NO_MATCHING_APPROVAL")
b.ts("Recon matched lines", [('sum(increase(recon_matched_total[5m]))', "matched")], "short")
b.ts("Settlement batch net amount", [('max(settlement_last_batch_net_amount)', "last batch net"),
                                     ('sum(increase(settlement_batch_amount_sum[10m]))', "net settled (10m)")], "currencyUSD")
b.ts("Settlement batches by status", [('sum by (status) (increase(settlement_batches_total[10m]))', "{{status}}")], "short")
b.ts("Captured vs settled payments", [('sum(rate(payments_total{status="CAPTURED"}[5m]))', "captured/s"),
                                      ('sum(rate(payments_total{status="SETTLED"}[5m]))', "settled/s"),
                                      ('sum(rate(payments_total{status="REFUNDED"}[5m]))', "refunded/s")], "reqps")
b.ts("Ledger journals by type", [('sum by (entry_type) (rate(ledger_journals_total[5m]))', "{{entry_type}}")], "reqps")
b.logs("Reconciliation exceptions", '{service="reconciliation-service"} |= "RECON EXCEPTION"')
b.logs("Settlement logs", '{service="settlement-service"}', h=8)
b.write()

# ---------------------------------------------------------------------------------------------- jvm
b = Board("jvm", "JVM and resources", ["payments", "jvm"])
sel = 'application=~"$service"'
b.ts("Heap used", [(f'sum by (application) (jvm_memory_used_bytes{{{sel}, area="heap"}})', "{{application}}")], "bytes",
     desc="A steady climb that never drops after GC is a memory leak (scenario 8: fraud-service)")
b.ts("Heap used % of max", [(f'sum by (application) (jvm_memory_used_bytes{{{sel}, area="heap"}}) / sum by (application) (jvm_memory_max_bytes{{{sel}, area="heap"}})', "{{application}}")],
     "percentunit", thresholds=[{"color": "transparent", "value": None}, {"color": RED, "value": 0.85}])
b.ts("GC pause time per second", [(f'sum by (application) (rate(jvm_gc_pause_seconds_sum{{{sel}}}[1m]))', "{{application}}")], "s")
b.ts("CPU usage", [(f'max by (application) (process_cpu_usage{{{sel}}})', "{{application}}")], "percentunit")
b.ts("Live threads", [(f'max by (application) (jvm_threads_live_threads{{{sel}}})', "{{application}}")], "short")
b.ts("DB connections active / pending", [(f'sum by (application) (hikaricp_connections_active{{{sel}}})', "{{application}} active"),
                                         (f'sum by (application) (hikaricp_connections_pending{{{sel}}})', "{{application}} pending")], "short")
b.ts("HTTP requests per second", [(f'sum by (application) (rate(http_server_requests_seconds_count{{{sel}, uri!~"/actuator.*"}}[1m]))', "{{application}}")], "reqps")
b.ts("Uptime", [(f'max by (application) (process_uptime_seconds{{{sel}}})', "{{application}}")], "s")
b.write([SERVICE_VAR])

print("dashboards written to", OUT)
