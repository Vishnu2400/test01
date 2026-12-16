# Postman collection

Import `payments-platform.postman_collection.json` into Postman (File → Import).

- Start the platform first with `make up`.
- Collection variables hold the URLs (`gateway`, `ledger`, `sim`, ...) and the demo keys
  (`apiKey` = `sk_test_coffee`, `adminKey` = `admin-secret`). Change `apiKey` to try another merchant.
- "Create payment" saves the new payment id in `paymentId`, so capture, refund, ledger and
  authorization requests work right after it.
- Change `idemKey` to send a new payment; keep it the same to see the idempotent replay.

Run it from the command line with Newman:

```bash
npx newman run postman/payments-platform.postman_collection.json --folder "1. Payments (via gateway)"
```

Regenerate the collection with `python3 scripts/gen_postman.py`.
