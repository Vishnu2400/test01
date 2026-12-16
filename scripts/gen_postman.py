"""Writes postman/payments-platform.postman_collection.json. Run: python3 scripts/gen_postman.py"""
import json, pathlib

def req(name, method, url, headers=None, body=None, tests=None, desc=None):
    host_var, _, path = url.partition("/")
    r = {"method": method,
         "header": [{"key": k, "value": v} for k, v in (headers or {}).items()],
         "url": {"raw": "{{" + host_var + "}}/" + path, "host": ["{{" + host_var + "}}"], "path": path.split("?")[0].split("/")}}
    if "?" in path:
        r["url"]["query"] = [dict(zip(("key", "value"), q.split("="))) for q in path.split("?")[1].split("&")]
    if body is not None:
        r["body"] = {"mode": "raw", "raw": json.dumps(body, indent=2), "options": {"raw": {"language": "json"}}}
        r["header"].append({"key": "Content-Type", "value": "application/json"})
    if desc:
        r["description"] = desc
    item = {"name": name, "request": r}
    if tests:
        item["event"] = [{"listen": "test", "script": {"type": "text/javascript", "exec": tests}}]
    return item

M = {"X-API-Key": "{{apiKey}}"}
def pay(card, key="{{$guid}}", country="US", month=12, year=2030, amount=12.5, capture=True):
    return {"amount": amount, "currency": "USD", "cardToken": card, "expiryMonth": month,
            "expiryYear": year, "country": country, "capture": capture, "description": "postman test"}

save_id = ["const b = pm.response.json();", "if (b.id) pm.collectionVariables.set('paymentId', b.id);",
           "pm.test('has a response code', () => pm.expect(b.responseCode).to.be.a('string'));"]

folders = [
 ("1. Payments (via gateway)", [
   req("Create payment (approved, captured)", "POST", "gateway/payments",
       {**M, "Idempotency-Key": "{{idemKey}}"}, pay("tok_4111111111111111"),
       ["pm.test('201 or 200 replay', () => pm.expect(pm.response.code).to.be.oneOf([200, 201]));",
        "pm.test('approved', () => pm.expect(pm.response.json().responseCode).to.eql('00'));"] + save_id,
       "Send twice with the same Idempotency-Key: the second answer is 200 with header Idempotent-Replayed: true."),
   req("Create payment (authorize only)", "POST", "gateway/payments",
       {**M, "Idempotency-Key": "{{$guid}}"}, pay("tok_4111111111111111", capture=False), save_id),
   req("Capture payment", "POST", "gateway/payments/{{paymentId}}/capture", M),
   req("Get payment", "GET", "gateway/payments/{{paymentId}}", M),
   req("Payment history", "GET", "gateway/payments/{{paymentId}}/history", M),
   req("List payments", "GET", "gateway/payments?limit=20", M),
   req("Refund (partial)", "POST", "gateway/refunds/{{paymentId}}", M, {"amount": 5.00, "reason": "customer request"},
       desc="Leave out the body to refund the full captured amount. A payment can be refunded once; a second try gets 409."),
 ]),
 ("2. Decline examples", [
   req("51 insufficient funds", "POST", "gateway/payments", {**M, "Idempotency-Key": "{{$guid}}"}, pay("tok_4200000000000000")),
   req("05 blocked card", "POST", "gateway/payments", {**M, "Idempotency-Key": "{{$guid}}"}, pay("tok_5300000000000006")),
   req("54 expired card", "POST", "gateway/payments", {**M, "Idempotency-Key": "{{$guid}}"}, pay("tok_5400000000000005", month=1, year=2024)),
   req("59 stolen card", "POST", "gateway/payments", {**M, "Idempotency-Key": "{{$guid}}"}, pay("tok_4000000000000259")),
   req("59 blocked country", "POST", "gateway/payments", {**M, "Idempotency-Key": "{{$guid}}"}, pay("tok_4111111111111111", country="KP")),
   req("14 invalid card (Luhn)", "POST", "gateway/payments", {**M, "Idempotency-Key": "{{$guid}}"}, pay("tok_4111111111111112")),
   req("401 bad API key", "POST", "gateway/payments", {"X-API-Key": "sk_wrong", "Idempotency-Key": "{{$guid}}"}, pay("tok_4111111111111111")),
 ]),
 ("3. Merchants (admin)", [
   req("List merchants", "GET", "gateway/merchants", {"X-Admin-Key": "{{adminKey}}"}),
   req("Get merchant", "GET", "gateway/merchants/mer_coffee", {"X-Admin-Key": "{{adminKey}}"}),
   req("Create merchant", "POST", "gateway/merchants", {"X-Admin-Key": "{{adminKey}}"},
       {"name": "Demo Shop", "feeRate": 0.02, "settlementAccount": "GB00DEMO00000001",
        "webhookUrl": "http://payment-simulator:8090/webhooks/demo"},
       desc="The answer contains the new merchant id and its API key (shown only once)."),
 ]),
 ("4. Back office", [
   req("Ledger entries for payment", "GET", "ledger/ledger/payments/{{paymentId}}/entries"),
   req("Ledger accounts", "GET", "ledger/ledger/accounts"),
   req("Trial balance", "GET", "ledger/ledger/trial-balance"),
   req("Authorization record", "GET", "auth/authorizations/{{paymentId}}"),
   req("Run settlement now", "POST", "settlement/settlements/run"),
   req("Settlement batches", "GET", "settlement/settlements/batches"),
   req("Pending for settlement", "GET", "settlement/settlements/pending"),
   req("Recon runs", "GET", "recon/recon/runs"),
   req("Recon exceptions summary", "GET", "recon/recon/exceptions/summary"),
   req("Open recon exceptions", "GET", "recon/recon/exceptions?status=OPEN"),
   req("Webhook deliveries summary", "GET", "notification/notifications/deliveries/summary"),
   req("Issuer test cards", "GET", "issuer/issuer/cards"),
 ]),
 ("5. Simulator and scenarios", [
   req("Start traffic (20 TPS)", "POST", "sim/sim/start?tps=20"),
   req("Stop traffic", "POST", "sim/sim/stop"),
   req("Simulator status", "GET", "sim/sim/status"),
   req("List scenarios", "GET", "sim/sim/scenarios"),
   req("Scenario on: issuer-slow", "POST", "sim/sim/scenario/issuer-slow?enabled=true"),
   req("Scenario off: issuer-slow", "POST", "sim/sim/scenario/issuer-slow?enabled=false"),
   req("Scenario on (pick name)", "POST", "sim/sim/scenario/{{scenario}}?enabled=true"),
   req("Reset all scenarios", "POST", "sim/sim/scenario/reset"),
   req("Settle + reconcile now", "POST", "sim/sim/settle-now"),
   req("Flags of a service (authorization)", "GET", "auth/admin/flags"),
 ]),
]

ports = {"gateway": 8080, "auth": 8083, "issuer": 8085, "ledger": 8086, "settlement": 8087,
         "recon": 8088, "notification": 8089, "sim": 8090}
col = {
 "info": {"name": "Payments Platform (local)",
          "description": "Requests for the local payments platform. Start it with `make up`. See README.md.",
          "schema": "https://schema.getpostman.com/json/collection/v2.1.0/collection.json"},
 "variable": [{"key": k, "value": f"http://localhost:{p}"} for k, p in ports.items()] + [
   {"key": "apiKey", "value": "sk_test_coffee"}, {"key": "adminKey", "value": "admin-secret"},
   {"key": "idemKey", "value": "order-1001"}, {"key": "paymentId", "value": ""},
   {"key": "scenario", "value": "duplicate-payments"}],
 "item": [{"name": n, "item": items} for n, items in folders],
}
out = pathlib.Path(__file__).resolve().parent.parent / "postman" / "payments-platform.postman_collection.json"
out.write_text(json.dumps(col, indent=2) + "\n")
print("wrote", out)
