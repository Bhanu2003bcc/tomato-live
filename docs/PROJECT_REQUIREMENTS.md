# Tomato Live: Project Requirements

**Status:** In development. Progress is tracked in the traceability table and the roadmap. Section 2 describes the repository before work began.
**Source:** `TOMATO_LIVE_AGENT_PROMPTS.md` (the "brief"). Section numbers below refer to it.
**Related:** [Technical decisions](TECHNICAL_DECISIONS.md) · [API contract](API_CONTRACT_CHECKLIST.md) · [Roadmap](IMPLEMENTATION_ROADMAP.md)

Anything the brief does not state is marked with a decision number such as **(D-05)**. Those are proposals until approved in the technical decisions document.

## 1. What we are building

A backend for ordering food in one city. A customer orders and pays, a restaurant accepts and cooks, and when the food is ready the system offers the delivery to the nearest suitable rider. The customer watches the rider move and sees an updating ETA. An AI assistant answers "where is my order?" and "why is it late?" from real data.

The hardest rule: **one order never goes to two riders, and no rider ever carries more than their capacity**, even when many things happen at once.

## 2. Current state

| Area | State |
|---|---|
| Application code, build file, tests, Docker, CI, docs | None. The folder held only the prompt pack. |
| Requirements M1 to M7, G1, G2, bonuses | All missing |
| Existing work to preserve | The prompt pack only |
| Git | `/home/lol/Tomato` has no repository of its own. Its git root is the home directory `/home/lol`, whose one commit belongs to another project **(D-01)** |

## 3. Roles

| Role | Can do |
|---|---|
| Customer | Create, view and track own orders; cancel within the rules; ask support about own orders |
| Restaurant | View own orders; accept, mark ready, cancel within the rules |
| Rider | Send own location; list, accept and reject own offers; mark assigned orders picked up and delivered |
| Admin | View any order; perform operational actions, which are recorded in history |

## 4. Requirements

Priority: **Must** = mandatory in the brief. **Should** = good-to-have, or needed for quality. **Could** = bonus.
Test IDs describe planned coverage; section 8 shows what exists.

### Functional (FR)

| ID | Description | Priority | Module | API / event / data | Acceptance criteria | Test |
|---|---|---|---|---|---|---|
| FR-01 | Register and log in; receive a JWT (M1) | Must | auth | Auth endpoints (D-08); `users` | Valid login returns a token; wrong password returns 401; public registration cannot create an admin | T-AUTH-1 |
| FR-02 | Four roles with ownership checks (M1) | Must | auth | All endpoints | Wrong role or another user's resource is refused | T-AUTH-2 |
| FR-03 | Validation and one error format (M1) | Must | common | All endpoints | Every 4xx/5xx has the same JSON shape and leaks no stack trace | T-ERR-1 |
| FR-04 | Create an order with a server-calculated total (M2) | Must | order | `POST /api/orders`; `orders`, `order_items` | Response has `id`, `status`, `total`; status is `PLACED`; client totals are ignored | T-ORD-1 |
| FR-05 | Order creation is idempotent (M2) | Must | order | `Idempotency-Key`; unique (customer, key) | Same key and body returns the same order; 20 parallel copies create one order | T-ORD-2 |
| FR-06 | Only legal status changes (M2) | Must | order | `POST /api/orders/{id}/status`; `order_status_history` | Every pair in section 6 behaves as listed; illegal ones return 409 and change nothing | T-ORD-3 |
| FR-07 | Cancellation rules (M2) | Must | order | `OrderCancelled` | Allowed only as in section 6 (D-10); open offers close and capacity is released | T-ORD-4 |
| FR-08 | View an order | Must | order | `GET /api/orders/{id}` | Owner, its restaurant, its assigned rider and admin only | T-ORD-5 |
| FR-09 | Rider location ingestion (M3) | Must | rider | `POST /api/riders/{id}/location`; Redis GEO | Valid ping is searchable at once; bad coordinates return 400; a rider can update only themself | T-LOC-1 |
| FR-10 | Rider goes offline after 60 s of silence (M3) | Must | rider | last-seen time | Eligible at 59.9 s, offline at 60 s (D-14) | T-LOC-2 |
| FR-11 | READY order goes to the nearest eligible rider (M4) | Must | dispatch | `OrderReady`, `DispatchRequested`; `rider_offers` | Nearest online rider in radius with spare capacity gets the offer; the HTTP request does not wait for dispatch | T-DSP-1 |
| FR-12 | Rider lists offers | Must | dispatch | `GET /api/riders/{id}/offers` | Only that rider's pending, unexpired offers, in the exact shape | T-DSP-2 |
| FR-13 | Rider accepts an offer (M4) | Must | dispatch | accept endpoint; `rider_assignments` | One winner; expired, foreign or used offers are refused | T-DSP-3 |
| FR-14 | Next rider on expiry (30 s) or rejection (M4) | Must | dispatch | `RiderOfferExpired`; reject endpoint (D-07) | Next candidate is offered; the previous rider's reservation is released | T-DSP-4 |
| FR-15 | No rider available | Must | dispatch | Retry schedule (D-13) | Order stays `READY`, is retried, and is visible to operations | T-DSP-5 |
| FR-16 | Live tracking (M5) | Must | tracking | `GET /api/orders/{id}/track` (SSE) | Immediate snapshot, then location, status and ETA events | T-TRK-1 |
| FR-17 | Updating ETA (M5) | Must | tracking | ETA in SSE events | Changes as the rider moves; `null` when location is missing or stale (D-15) | T-TRK-2 |
| FR-18 | Signed payment webhook (M6) | Must | payment | `POST /api/payments/webhook`; `payments`, `payment_webhook_events` | Valid event marks payment succeeded exactly once | T-PAY-1 |
| FR-19 | Payment gates acceptance (M6) | Must | order, payment | status endpoint | `ACCEPTED` before payment returns 409 | T-PAY-2 |
| FR-20 | Mock payment provider (M6) | Must | payment | Signed call to the webhook | Sends the same signed format an outside caller would | T-PAY-3 |
| FR-21 | Grounded AI support (M7) | Must | support | `POST /api/support/ask` | Status, ETA and reasons match the database; unknown facts are stated as unknown | T-AI-1 |
| FR-22 | Classify delay reasons for operations (M7) | Must | support | `GET /api/support/delays` | Each late order gets one category from Prompt 13; recorded facts and AI guesses are labelled apart | T-AI-2 |
| FR-23 | Evaluation actors hook | Must | eval | `POST /api/eval/actors` | Exact shape; off by default; tokens work on normal endpoints | T-EVAL-1 |
| FR-24 | OpenAPI at `/docs` | Must | common | `/docs` | All ten contract endpoints are listed with schemas and JWT security | T-DOC-1 |
| FR-25 | Simulator: 200 orders, 100 moving riders (G2) | Should | scripts | Public API only | Zero duplicate assignments and capacity violations | T-SIM-1 |
| FR-26 | Batch two orders on one route | Could | dispatch | none yet | Defined only if approved after the mandatory work | none yet |
| FR-27 | Surge-aware assignment | Could | dispatch | none yet | As above | none yet |
| FR-28 | Rate limiting: 10 wrong passwords per email in 15 minutes | Could | auth | HTTP 429 | Must not block the evaluator's burst | T-SEC-6 |

### Data consistency (DATA)

| ID | Description | Priority | Module | Data / event | Acceptance criteria | Test |
|---|---|---|---|---|---|---|
| DATA-01 | At most one active assignment per order | Must | dispatch | Partial unique index on `rider_assignments` | The database itself rejects a second one | T-RACE-1 |
| DATA-02 | Rider load never exceeds capacity | Must | dispatch | Conditional update and check constraint | 50 orders racing for one slot: one wins | T-RACE-2 |
| DATA-03 | Accept and expiry have one outcome | Must | dispatch | Offer row status, `expires_at` | Never both accepted and expired | T-RACE-3 |
| DATA-04 | Duplicate queue messages are harmless | Must | dispatch | Idempotent consumers | Ten deliveries of one message give one assignment | T-RACE-4 |
| DATA-05 | No lost events after a crash | Must | infrastructure | `outbox_events` | Kill before publish; the event is sent after restart | T-OUT-1 |
| DATA-06 | One payment event has one financial effect | Must | payment | Unique event ID | Parallel duplicates cause one transition | T-PAY-4 |
| DATA-07 | PostgreSQL is the source of truth | Must | all | Redis holds only live location data | Wiping Redis loses no order, payment, offer or assignment | T-FAIL-1 |
| DATA-08 | Capacity count can be checked and repaired | Should | dispatch | Reconciliation query | Count equals active assignments plus pending offers | T-DSP-6 |

### Security (SEC)

| ID | Description | Priority | Module | API / data | Acceptance criteria | Test |
|---|---|---|---|---|---|---|
| SEC-01 | Passwords hashed; JWT signature and expiry checked | Must | auth | `users` | Tampered or expired tokens return 401 | T-SEC-1 |
| SEC-02 | Webhook HMAC over exact raw bytes, constant-time compare | Must | payment | `X-Signature` | One changed byte, including whitespace, is refused | T-SEC-2 |
| SEC-03 | Webhook timestamp tolerance and replay protection | Must | payment | `t=` value | Old or far-future timestamps are refused (D-12) | T-SEC-3 |
| SEC-04 | Customers cannot track others' orders | Must | tracking | track endpoint | Refused before any event is sent | T-SEC-4 |
| SEC-05 | AI tools enforce the caller's identity | Must | support | Tool layer | A prompt injection naming another order reveals nothing | T-SEC-5 |
| SEC-06 | No secrets in git or logs | Must | all | Environment variables | Secret scan passes | T-SEC-7 |

### Performance (PERF)

These are targets, not measurements.

| ID | Description | Priority | Module | API / data | Acceptance criteria | Test |
|---|---|---|---|---|---|---|
| PERF-01 | 50,000 orders/day (about 0.6/s average) | Must | order | orders | Sustained with no errors | T-LOAD-1 |
| PERF-02 | Burst of 300 orders in 2 minutes (2.5/s) | Must | order, dispatch | queue | No lost jobs, no invariant broken | T-LOAD-2 |
| PERF-03 | 100+ riders every 5 s (about 20 pings/s) | Must | rider | location | No PostgreSQL history row per ping | T-LOAD-3 |
| PERF-04 | Many tracking connections | Should | tracking | SSE | Connections are cleaned up; numeric target not in the brief (D-19) | T-LOAD-4 |

### Non-functional, integration, testing, deployment

| ID | Description | Priority | Module | API / data | Acceptance criteria | Test |
|---|---|---|---|---|---|---|
| NFR-01 | Modular monolith with thin controllers | Must | all | Package structure | Modules use each other's public services, not repositories | T-ARCH-1 |
| NFR-02 | Correlation IDs, health checks and key metrics | Should | infrastructure | Actuator | Readiness reflects dependencies; queue and outbox backlog visible | T-OPS-1 |
| INT-01 | RabbitMQ drives dispatch, with retry and dead-letter queues | Must | infrastructure | queues | A poison message is parked and does not block others | T-FAIL-2 |
| INT-02 | Redis outage is survivable | Must | rider, dispatch | Redis | Dispatch pauses and resumes; no order is lost | T-FAIL-1 |
| INT-03 | AI provider failure is handled | Must | support | AI provider | Factual fallback answer from order data (D-16) | T-AI-3 |
| TEST-01 | Unit tests for domain rules | Must | all | none | Pass in CI | CI |
| TEST-02 | Race tests on real PostgreSQL and RabbitMQ (G1) | Should | dispatch | Testcontainers | T-RACE-1 to T-RACE-4 pass repeatedly | CI |
| TEST-03 | Contract tests for all ten endpoints | Must | all | API | Every checklist row passes | T-EVAL-2 |
| DEP-01 | Whole system starts with Docker Compose | Must | infrastructure | Compose file | Healthy from a clean checkout | T-DEP-1 |
| DEP-02 | Evaluation deployment configured | Must | infrastructure | `EVAL_ENABLED`, `WEBHOOK_SECRET` | Hook on, required webhook secret set by environment | T-DEP-2 |
| DEP-03 | CI: build, tests, scans, image | Should | infrastructure | GitHub Actions | A failing check fails the pipeline | T-DEP-3 |

## 5. Payment states

| From | Trigger | To |
|---|---|---|
| (new order) | Order created | `PENDING` |
| `PENDING` | Valid `payment.succeeded`, amount equals total | `SUCCEEDED` |
| `PENDING` | Valid failure event (type name not in the brief, D-12) | `FAILED` |
| `FAILED` | Later valid `payment.succeeded` | `SUCCEEDED` (D-12) |
| `SUCCEEDED` | Order cancelled | `REFUNDED` (mock refund, D-10) |

Payment does not change the order status. It opens the gate: `PLACED → ACCEPTED` needs payment `SUCCEEDED`. Dispatch starts only at `READY`, which is reachable only through `ACCEPTED`, so an unpaid order can never be dispatched.

## 6. Order states

```mermaid
stateDiagram-v2
    [*] --> PLACED
    PLACED --> ACCEPTED: restaurant, payment succeeded
    ACCEPTED --> READY: restaurant
    READY --> PICKED_UP: assigned rider
    PICKED_UP --> DELIVERED: assigned rider
    PLACED --> CANCELLED
    ACCEPTED --> CANCELLED
    READY --> CANCELLED
    DELIVERED --> [*]
    CANCELLED --> [*]
```

The forward path is from the brief. **Who** may make each change, and the cancellation rows, are proposals (D-10).

| From | To | Who | Extra condition |
|---|---|---|---|
| PLACED | ACCEPTED | Restaurant | Payment succeeded |
| ACCEPTED | READY | Restaurant | none |
| READY | PICKED_UP | Assigned rider | Active assignment exists |
| PICKED_UP | DELIVERED | Assigned rider | none; capacity is released |
| PLACED | CANCELLED | Customer, restaurant, admin | Refund if paid |
| ACCEPTED | CANCELLED | Restaurant, admin | Refund |
| READY | CANCELLED | Admin | Refund; close offer or assignment; release capacity |

Every other pair is illegal, including skipping a step, going backwards, and leaving `DELIVERED` or `CANCELLED`. Rider assignment is **not** an order status: an assigned order remains `READY` until pickup.

## 7. Acceptance scenarios

**M1 Auth**
- Given customer A's token, when A reads customer B's order, then access is refused and no order data is returned.
- Given a request with no token or an expired one, when it calls a protected endpoint, then it gets 401 in the standard error format.

**M2 Orders**
- Given a new key, when a valid order is posted, then one `PLACED` order exists with a server-calculated total.
- Given that key was used, when the same body is posted again, then the original order is returned.
- Given that key was used, when a *different* body is posted, then the request is refused and no order is created.
- Given 20 simultaneous requests with one key, then exactly one order exists.
- Given a `PLACED` order, when `DELIVERED` is requested, then the result is 409 and the order is still `PLACED`.

**M3 Locations**
- Given a rider last seen 60 seconds ago, when dispatch runs, then that rider gets no offer.
- Given latitude 91, when a ping is sent, then it is refused and the previous location is kept.

**M4 Dispatch**
- Given riders at 1 km and 2 km, when an order becomes `READY`, then the 1 km rider gets the offer.
- Given the 1 km rider is full, then the 2 km rider gets it.
- Given an offer is 30 seconds old, when the rider accepts, then it is refused and the next rider is offered.
- Given a rider with one free slot and two orders racing for it, then only one order reserves the slot.
- Given accept and expiry run at the same moment, then exactly one takes effect.
- Given the same dispatch message arrives ten times, then at most one pending offer exists.
- Given no eligible rider, then the order stays `READY` and is offered once a rider becomes available.

**M5 Tracking**
- Given the owner connects, then a snapshot arrives first, followed by updates as the rider moves.
- Given another customer connects, then the stream is refused.
- Given the rider's last ping is stale, then the ETA is reported as unavailable, not guessed.

**M6 Payments**
- Given a correctly signed event with the right amount, then payment becomes `SUCCEEDED`.
- Given the same event twice, then the second has no further effect and is acknowledged.
- Given a wrong signature, a changed body or an old timestamp, then it is refused and nothing changes.
- Given a wrong amount, then payment does not succeed.
- Given an unpaid order, when the restaurant accepts, then the result is 409.

**M7 Support**
- Given an order with no rider, when asked "where is my order?", then the answer says no rider assignment is recorded.
- Given no recorded delay reason, when asked "why is it late?", then the answer says the reason is unknown.
- Given customer B asks about A's order, or asks the AI to ignore its rules, then no data about A is revealed.

## 8. Traceability

| Requirement (weight) | Requirement IDs | Roadmap phase | Status |
|---|---|---|---|
| M1 API and auth (10) | FR-01, 02, 03, 24; SEC-01 | 0, 1 | Built and tested |
| M2 State machine, idempotency (15) | FR-04 to 08 | 2 | Built and tested |
| M3 Location store (10) | FR-09, 10; PERF-03 | 4 | Built and tested |
| M4 Dispatch concurrency (20) | FR-11 to 15; DATA-01 to 05, 08; INT-01 | 5 | Built and tested, including races; independent review outstanding |
| M5 Tracking and ETA (15) | FR-16, 17; SEC-04; PERF-04 | 6 | Built and tested |
| M6 Payment webhook (10) | FR-18 to 20; DATA-06; SEC-02, 03 | 3 | Built and tested |
| M7 AI support (10) | FR-21, 22; SEC-05; INT-03 | 7 | Built and tested with a stand-in for Gemini; real Gemini answers not yet tried |
| Engineering (10) | NFR, TEST, DEP | All, mainly 0, 9, 10 | In progress: Compose, image, Render files and CI (tests, contract check) built; deployment, metrics and scans outstanding |
| Evaluator hooks (no separate weight) | FR-12, 23; TEST-03 | 1, 5, 8 | Built and tested, including a check from the outside (44 checks); to be repeated on the deployed server |
| G1, G2 | TEST-02; FR-25 | 5, 9 | G1 built and tested; G2 not started |
| Bonuses | FR-26 to 28 | After 10 | Not planned |
