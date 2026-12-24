# API contract review

Reviewed on 2026-12-24 against section 0 of the brief.

**Result:** every path, field, header and signature rule fixed by the brief is implemented as written. The main risk is something the brief leaves out: [the body of `POST /api/orders`](#open-points).

## Required endpoints

Every endpoint returns errors in the same format, 400 for malformed input and 401 for a missing or invalid token. The table lists what is specific to each.

| Endpoint | Who | Success | Other refusals |
|---|---|---|---|
| `POST /api/orders` | Customer | 201; 200 when an `Idempotency-Key` is repeated | 403 other roles; 422 same key, different order |
| `POST /api/orders/{id}/status` | Depends on the step | 200 | 403 wrong person; 404; 409 illegal step or unpaid |
| `GET /api/orders/{id}` | Its customer, restaurant or rider; admin | 200 | 403; 404 |
| `GET /api/orders/{id}/track` | Its customer; admin | 200, event stream | 403; 404; 429 above 10 streams for one order |
| `POST /api/riders/{id}/location` | That rider | 200 | 403; 503 without Redis |
| `GET /api/riders/{id}/offers` | That rider | 200; an empty list if there are none | 403 |
| `POST /api/riders/{id}/offers/{offerId}/accept` | That rider | 200 | 403; 404; 409 expired, answered or cancelled |
| `POST /api/payments/webhook` | Anyone with a valid signature | 200, also for repeated events | 401 bad signature or older than 5 minutes; 404 unknown order; 422 wrong amount |
| `POST /api/support/ask` | Its customer | 200 | 403; 404 |
| `POST /api/eval/actors` | Anyone, while `EVAL_ENABLED=true` | 200 | 404 when switched off, which is the default |

## Exact details

| Fixed by the brief | Checked by |
|---|---|
| Order has `id`, `status`, `total` | `OrderApiTest`, contract check |
| Actors request and response, with no extra fields | `EvalActorsTest`, `EvalDisabledTest`, contract check |
| Offers are `{ "offers": [{ "offer_id", "order_id" }] }` | `DispatchTest`, contract check |
| `X-Signature: t=…,v1=…` over the raw bytes | `WebhookSignatureTest`, `PaymentApiTest`, contract check |
| An event is processed once, even when copies arrive together | `PaymentApiTest`, contract check |
| One order per `Idempotency-Key`, even when requests arrive together | `OrderApiTest`, contract check |
| Offers expire after 30 seconds and the next rider is asked | `DispatchTest`, contract check |

`scripts/contract_check.py` is the contract check. It uses only the public API of a running server, as an evaluator would, and makes 44 checks in about 40 seconds. CI runs it on every push.

```bash
WEBHOOK_SECRET=... python3 scripts/contract_check.py http://localhost:8080
```

## Open points

1. **The order body is our guess (D-06).** The brief does not define it, nor how a caller learns prices. Ours needs `restaurant_id`, `items[].menu_item_id`, `items[].quantity` and `delivery_location`, and a call to `GET /api/restaurants/{id}/menu` first. An automatic evaluator that sends anything else gets 400, and then nothing after it can be tested. Only the original assignment or a sample request can settle this.
2. **Other bodies are also our choice (D-09):** order status, rider location, support, tracking events and errors. They are simpler and follow the names used in the brief, so the risk is lower.
3. **Rejecting an offer** has no endpoint in the brief although the rules require it. We added `POST /api/riders/{id}/offers/{offerId}/reject` (D-07).
