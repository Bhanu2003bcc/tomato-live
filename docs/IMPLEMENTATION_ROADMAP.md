# Tomato Live: Implementation Roadmap

**Status:** Phases 0 to 7 complete. Phase 8 is built and tested except for 8.3: the owner has to create the servers with the [deployment guide](deployment/DEPLOYMENT.md), and the contract check must then pass against them. Phase 7 has not been tried with a real Gemini key. The independent dispatch review (Prompt 10) has not been done; only the author has reviewed the code. The separate design documents (Prompts 03 to 06) were skipped when the owner asked to start building; design choices are recorded in the technical decisions instead.

Each numbered task is meant to be built, tested and reviewed alone. A phase is complete only when its exit check passes in an automated test.

## 1. Order of work

```mermaid
flowchart LR
    A[Approve decisions] --> D[Design: Prompts 03-06]
    D --> P0[0 Foundation]
    P0 --> P1[1 Auth and actors hook]
    P1 --> P2[2 Orders]
    P1 --> P4[4 Locations]
    P2 --> P3[3 Payments]
    P3 --> P5[5 Dispatch]
    P4 --> P5
    P5 --> P6[6 Tracking]
    P6 --> P7[7 AI support]
    P7 --> P8[8 Evaluator check]
    P8 --> P9[9 Load and failure tests]
    P9 --> P10[10 Production]
```

**Why this order:** dispatch carries the most points (20) but needs orders, payments and locations first. The path to it is therefore kept as short as possible. Phases 2 to 5 cover 55 of the 100 points. Phase 4 needs only Phase 1, so it can run alongside 2 and 3.

## 2. Before coding

| Step | Output | Needs |
|---|---|---|
| Approve decisions | D-01, D-02, D-03 and D-06 settled. D-04 can wait until Phase 7. D-05 can wait until Phase 8 | Owner |
| Prompt 03 | Architecture and event design | Approved decisions |
| Prompt 04 | Dispatch, expiry and ETA analysis | Prompt 03 |
| Prompt 05 | Database schema and locking rules | Prompt 04 |
| Prompt 06 | Detailed task breakdown | Prompt 05 |

## 3. Phases

### Phase 0: Foundation (part of Engineering, 10)
Depends on: approved design.

| Task | Result |
|---|---|
| 0.1 | Project git repository, `.gitignore`, Spring Boot skeleton, health endpoint, one passing test |
| 0.2 | Docker Compose with PostgreSQL, Redis and RabbitMQ; `.env.example` |
| 0.3 | Flyway connected; Testcontainers test proving migrations run |
| 0.4 | Standard error format, correlation ID, injectable clock |
| 0.5 | OpenAPI at `/docs` |
| 0.6 | Basic CI: build and tests |

**Exit check:** a clean checkout starts, reports healthy and serves `/docs`.

### Phase 1: Auth and actors hook (API/auth, 10)
Depends on: 0.

| Task | Result |
|---|---|
| 1.1 | Users with password hashing; registration and login |
| 1.2 | JWT checking and role rules |
| 1.3 | Restaurant (with menu) and rider profiles; shared ownership checks. A customer needs no profile table: it is a user with the customer role |
| 1.4 | `POST /api/eval/actors`, off by default |

**Exit check:** hook tokens work; wrong role, wrong owner and expired tokens are refused; the hook returns 404 when off.

### Phase 2: Orders (State machine/idempotency, 15)
Depends on: 1, and D-06.

| Task | Result |
|---|---|
| 2.1 | Create and read orders with a server-side total |
| 2.2 | `Idempotency-Key`, including parallel requests |
| 2.3 | State machine as pure Java, testing every state pair |
| 2.4 | Status endpoint with role rules, row locking, history and cancellation |
| 2.5 | Outbox table, written in the same transaction as the status change |

**Exit check:** T-ORD-1 to T-ORD-5 pass. Until Phase 3, `ACCEPTED` is always refused because no payment can succeed.

### Phase 3: Payments (Payment webhook, 10)
Depends on: 2.

| Task | Result |
|---|---|
| 3.1 | Payment record created with each order |
| 3.2 | Raw-body signature and timestamp check |
| 3.3 | Event deduplication, amount check, state change; opens the acceptance gate |
| 3.4 | Mock provider that sends signed events; mock refund |

**Exit check:** T-PAY-1 to T-PAY-4, T-SEC-2 and T-SEC-3 pass, including parallel duplicates.

### Phase 4: Rider locations (Location store, 10)
Depends on: 1.

| Task | Result |
|---|---|
| 4.1 | Location endpoint with validation; stored in Redis GEO with last-seen time |
| 4.2 | Nearby search that skips riders silent for 60 s; cleanup of old entries |

**Exit check:** the 60-second boundary is proved with a controlled clock.

### Phase 5: Dispatch (Dispatch concurrency, 20)
Depends on: 2, 3, 4. Highest risk, so its tasks are smallest.

| Task | Result |
|---|---|
| 5.1 | Outbox publisher to RabbitMQ; idempotent consumer; retry and dead-letter queues |
| 5.2 | Offer and assignment tables with constraints; atomic capacity reservation |
| 5.3 | Worker picks the nearest eligible rider and creates an offer |
| 5.4 | List and accept offers |
| 5.5 | Reject, 30 s expiry and next-rider fallback |
| 5.6 | Retry when no rider is available; release capacity on delivery and cancellation |
| 5.7 | Race tests on real PostgreSQL and RabbitMQ (G1) |

**Exit check:** T-RACE-1 to T-RACE-4 pass repeatedly. **Then run the independent review in Prompt 10.**

### Phase 6: Tracking (Realtime tracking/ETA, 15)
Depends on: 5.

| Task | Result |
|---|---|
| 6.1 | Authorized SSE connection with snapshot, heartbeat and cleanup |
| 6.2 | Live status and location events |
| 6.3 | ETA, including missing and stale locations |
| 6.4 | Reconnect by fresh snapshot |

**Exit check:** a moving test rider changes the location and ETA on the owner's stream; another customer is refused.

### Phase 7: AI support (AI support, 10)
Depends on: 6 (uses its ETA), and D-04.

| Task | Result |
|---|---|
| 7.1 | Read-only support tools with ownership checks |
| 7.2 | Rule-based delay classification from timestamps |
| 7.3 | Template answers at `POST /api/support/ask`, without AI |
| 7.4 | Spring AI tool calling, falling back to 7.3 |

**Exit check:** answers match the database; injection and AI-failure tests pass.

### Phase 8: Evaluator check
Depends on: 7, and D-05.

| Task | Result |
|---|---|
| 8.1 ☑ | Contract tests for every row of the API checklist |
| 8.2 ☑ | One full flow using only public endpoints and hook tokens |
| 8.3 ☐ | First evaluation deployment; repeat 8.2 against it, including SSE |

**Exit check:** every checklist box is ticked from a passing test.

### Web app (requested by the user, outside the brief)
Depends on: 8. Lives in [`web/`](../web/README.md).

| Task | Result |
|---|---|
| W1 | Read-only endpoints for lists, details and admin numbers |
| W2 | Accounts, session cookie, allowlisted forwarding, security headers |
| W3 | Customer: find a restaurant, order, pay, follow live, ask for help |
| W4 | Restaurant and rider |
| W5 | Admin panel |
| W6 | Limit on wrong passwords, browser tests in CI, Vercel guide |
| W7 | Food photos, categories, search by dish |

**Exit check:** browser tests for every role pass against the real server. Open: the same flow on Vercel, once deployed.

### Phase 9: Load, failure and simulation (G2, Engineering)
Depends on: 8.

| Task | Result |
|---|---|
| 9.1 | Simulator: 200 orders, 100 moving riders |
| 9.2 | Burst test: 300 orders in 2 minutes (done, includes 9.1: [results](testing/SIMULATION_RESULTS.md)) |
| 9.3 | Failure tests: Redis, RabbitMQ and worker interruptions |

**Exit check:** zero duplicate assignments, capacity violations or lost orders; results recorded as measured.

### Phase 10: Production readiness (Engineering, 10)
Depends on: 9.

| Task | Result |
|---|---|
| 10.1 | Metrics, structured logs, graceful shutdown |
| 10.2 | Full CI: scans and image build |
| 10.3 | Security audit, README, recovery guide, final audit |

Bonuses (batching, surge) are considered only after this phase.

## 4. What can be delayed if time is short

Delay in this order: bonuses, then 9.3, 10.1, and the scans in 10.2. Do not delay 5.7, 8.1 or 8.3: they show that the most valuable work functions and that the evaluator can reach it.

## 5. First implementation task

**Task 0.1.** Once D-01 and D-02 are approved and the design steps are complete:

- **Scope:** create the project's own git repository, `.gitignore`, `pom.xml`, the main class, a health endpoint and one test.
- **Not included:** database, Redis, RabbitMQ, security or business code.
- **Done when:** `mvn verify` passes, the application starts, the health endpoint returns 200, and `git rev-parse --show-toplevel` prints `/home/lol/Tomato`.
