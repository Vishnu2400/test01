-- Demo merchants with well known test API keys (see README). Keys are stored as SHA-256 hashes.
INSERT INTO merchants (id, name, api_key_hash, webhook_url, settlement_account, fee_rate) VALUES
 ('mer_coffee', 'Coffee Corner',  encode(sha256('sk_test_coffee'::bytea), 'hex'), 'http://payment-simulator:8090/webhooks/mer_coffee', 'GB00FAKE00000000000001', 0.0290),
 ('mer_books',  'Page Turner Books', encode(sha256('sk_test_books'::bytea), 'hex'),  'http://payment-simulator:8090/webhooks/mer_books',  'GB00FAKE00000000000002', 0.0250),
 ('mer_travel', 'Blue Sky Travel', encode(sha256('sk_test_travel'::bytea), 'hex'), 'http://payment-simulator:8090/webhooks/mer_travel', 'GB00FAKE00000000000003', 0.0150);
