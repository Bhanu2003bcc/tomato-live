# Tomato Live: API Contract Checklist

**Status:** `/docs`, the actors hook, the three order endpoints, the payment webhook, rider location, rider offers, live tracking and support pass automated tests. All ten mandatory endpoints are accounted for, and [scripts/contract_check.py](../scripts/contract_check.py) checks them against a running server. The [contract review](api/API_CONTRACT_REVIEW.md) compares them with the brief.

The most important distinction in this document:

- **Fixed** means the brief states it. It must not change.
- **Proposed** means the brief is silent and we are guessing. An automated evaluator may expect something else, so confirm these against the original assignment if you have it.

## 1. Endpoint checklist

The brief names these addresses without a version. Each also exists under `/api/v1`, such as `POST /api/v1/orders`, and leads to the same code; a test compares the two lists.

| # | Endpoint | Role | Success (proposed) | Phase | Done |
|---|---|---|---|---|---|
| 1 | `POST /api/orders` | Customer | 201 | 2 | ☑ |
| 2 | `POST /api/orders/{id}/status` | Depends on transition | 200 | 2 | ☑ |
| 3 | `POST /api/riders/{id}/location` | That rider | 200 | 4 | ☑ |
| 4 | `POST /api/riders/{id}/offers/{offerId}/accept` | That rider | 200 | 5 | ☑ |
| 5 | `GET /api/riders/{id}/offers` | That rider | 200 | 5 | ☑ |
| 6 | `GET /api/orders/{id}` | Owner, restaurant, assigned rider, admin | 200 | 2 | ☑ |
| 7 | `GET /api/orders/{id}/track` | Owner, admin | 200, `text/event-stream` | 6 | ☑ |
| 8 | `POST /api/payments/webhook` | No JWT; signature instead | 200 | 3 | ☑ |
| 9 | `POST /api/support/ask` | Customer | 200 | 7 | ☑ |
| 10 | `POST /api/eval/actors` | No JWT; environment flag | 200 | 1 | ☑ |
| + | `GET /docs` | Public | 200 or redirect to the UI | 0 | ☑ |

## 2. Fixed contracts

### Orders
- ☑ `POST /api/orders` supports the `Idempotency-Key` header.
- ☑ Order JSON includes `id`, `status` and `total`.
- ☑ Status values: `PLACED`, `ACCEPTED`, `READY`, `PICKED_UP`, `DELIVERED`, `CANCELLED`.

### Evaluation actors: `POST /api/eval/actors`

```json
{
  "riders": 10,
  "restaurants": 5,
  "customers": 20,
  "near": { "lat": 28.6139, "lng": 77.2090 },
  "rider_capacity": 2
}
```

```json
{
  "riders": [{ "id": "...", "token": "...", "capacity": 2 }],
  "restaurants": [{ "id": "...", "token": "..." }],
  "customers": [{ "id": "...", "token": "..." }]
}
```

- ☑ Array lengths match the requested counts.
- ☑ Disabled by default; enabled only by an explicit environment flag.
- ☑ Separate from normal registration.
- ☑ A rider's `id` is the same ID used in `/api/riders/{id}/...`.

### Rider offers: `GET /api/riders/{id}/offers`

```json
{ "offers": [{ "offer_id": "...", "order_id": "..." }] }
```

- ☑ `offers` is an empty array, not missing or null, when there are none.

### Payment webhook: `POST /api/payments/webhook`

```json
{
  "id": "provider-event-id",
  "type": "payment.succeeded",
  "data": { "order_id": "order-id", "amount": 100.00 }
}
```

Header: `X-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256(secret, "<t>.<raw body>")>`

- ☑ The signature is checked against the raw bytes, before JSON parsing.
- ☐ The evaluation deployment uses secret `whsec_aiopen_r2_test`, supplied through `WEBHOOK_SECRET`.
- ☑ Timestamp tolerance, constant-time comparison, event deduplication, amount check, replay protection.
- ☑ `100`, `100.0` and `100.00` are treated as the same amount.

### Behaviour visible through the API
- ☑ Offers expire after 30 seconds.
- ☑ Riders silent for 60 seconds are offline.
- ☑ Dispatch runs after, not inside, the `READY` request.
- ☑ `ACCEPTED` is refused before payment succeeds.

## 3. Gaps in the contract

| Gap | Why it matters | Proposed default | Decision |
|---|---|---|---|
| **Create-order request body is not defined** | An evaluator must send some body; a mismatch makes order creation, and everything after it, fail | See below | D-06 |
| **No menu or price source is defined.** The actors hook returns only restaurant `id` and `token` | The server must calculate `total`, but a caller has no way to learn valid items or prices | See below | D-06 |
| **No reject endpoint is listed**, yet M4 requires handling rejection | Riders could only let offers expire | Add `POST /api/riders/{id}/offers/{offerId}/reject` | D-07 |
| Auth endpoints are not listed | M1 needs login | `POST /api/auth/register`, `POST /api/auth/login` | D-08 |
| How tokens are sent | Every call depends on it | `Authorization: Bearer <token>`, including SSE | D-08 |
| Status request body | Used throughout the evaluator flow | `{ "status": "ACCEPTED" }` | D-09 |
| Location request body | Same | `{ "lat": 28.61, "lng": 77.20 }`, matching the names in `near` | D-09 |
| Accept response body | A client may check it | `offer_id`, `order_id`, `status` | D-09 |
| Support request and response bodies | A client must send an order reference | Request `{ "order_id", "question" }`; response `{ "answer", "order_id", "status", "answered_by" }` | D-09 |
| SSE event names and fields | Clients parse them | Events `snapshot`, `location`, `status`, `eta` | D-09 |
| Error body and status codes | M1 asks for consistency, not a shape | Section 4 | D-09 |
| Behaviour without `Idempotency-Key` | "Must support" does not say "must require" | Accept the request; no deduplication | D-11 |

### Proposed create-order body

```json
{
  "restaurant_id": "...",
  "items": [{ "menu_item_id": "...", "quantity": 2 }],
  "delivery_location": { "lat": 28.62, "lng": 77.21 }
}
```

This needs an extra `GET /api/restaurants/{id}/menu` endpoint, and the actors hook would give each evaluation restaurant a small menu. It is the clean design, but **an evaluator that knows only the fixed contract could not find a `menu_item_id`**. The original assignment, or a sample evaluator script, is the only reliable way to settle this. D-06 lists alternatives.

### Tracking events in use

`location` is null in the snapshot until a rider accepts. `eta` holds exactly one non-null value.

| Event | Fields |
|---|---|
| `snapshot` (always first) | `order_id`, `status`, `location`, `eta` |
| `status` | `status`, `changed_at` |
| `location` | `lat`, `lng`, `recorded_at`, `stale` |
| `eta` | `eta_seconds`, or `unavailable_reason`: `NO_RIDER_ASSIGNED`, `RIDER_LOCATION_UNKNOWN`, `RIDER_LOCATION_STALE`, `ORDER_FINISHED` |

A comment line is sent every 15 seconds to keep the connection open. The stream ends when the order finishes or the token expires.

### Supporting endpoints added so far

| Endpoint | Role | Notes |
|---|---|---|
| `POST /api/auth/register` | Public | Customer, restaurant (needs `location`) or rider. Returns `id`, `role`, `token` |
| `POST /api/auth/login` | Public | Returns `id`, `role`, `token` |
| `GET /api/restaurants/{id}/menu` | Any signed-in user | Returns `items` with `id`, `name`, `price` |
| `POST /api/restaurants/{id}/menu` | That restaurant | Adds an item |
| `POST /api/payments/mock/{orderId}` | That order's customer | Development only, off by default (`MOCK_PAYMENTS_ENABLED`). Body `{ "succeed": true }` |
| `POST /api/riders/{id}/offers/{offerId}/reject` | That rider | Declines an offer; the next rider is asked at once |
| `GET /api/support/delays?hours=24` | Admin | Late orders by category |
| `DELETE /api/restaurants/{id}/menu/{itemId}` | That restaurant | Takes a dish off the menu; past orders keep it |
| `GET /api/restaurants?q=&lat=&lng=` | Any signed-in user | At most 50 restaurants whose name or a dish contains `q`, without evaluation ones. `dishes` holds up to 12 names, matches first; `price_from` is the lowest price |
| `GET /api/restaurants/{id}` | Any signed-in user | Its name and place |
| `GET /api/orders?status=&paid=&after=&limit=` | Everyone, their own; admin: all | Newest first. `next` goes into `after` for the next page |
| `GET /api/orders/{id}/details` | As `GET /api/orders/{id}` | Adds names, payment status and history |
| `GET /api/riders/{id}/offers/{offerId}` | That rider | Where an open offer leads and how long it lasts |
| `GET /api/admin/overview`, `GET /api/admin/riders` | Admin | The last 24 hours in numbers; riders on shift |

Actor limits: each count is 0 to 1000 and `rider_capacity` is 1 to 100. Each evaluation restaurant gets a three-item menu.

## 4. Proposed errors

```json
{
  "error": { "code": "ILLEGAL_TRANSITION", "message": "Order cannot move from PLACED to READY" },
  "correlation_id": "..."
}
```

| Case | Code |
|---|---|
| Invalid body, coordinates or quantity | 400 |
| Missing, invalid or expired token; bad webhook signature or timestamp | 401 |
| Wrong role; another user's resource | 403 |
| Unknown resource; actors hook while disabled | 404 |
| Illegal transition; unpaid acceptance; offer expired, used or lost | 409 |
| Idempotency key reused with a different body; webhook amount mismatch | 422 |
| More than 10 open tracking streams for one order; 10 wrong passwords for one email within 15 minutes | 429 |
| Redis or the database is unreachable | 503 |

The webhook answers `{ "result": "PROCESSED" }`, `DUPLICATE` or `IGNORED`. A signed event for an unknown order returns 404.

A duplicate webhook event returns 200, so the provider stops retrying. An idempotent replay returns the original order with 200, and first creation returns 201.

## 5. Verification rule

A box is ticked only when an automated contract test for it passes. Deployed behaviour is verified separately from local behaviour.
