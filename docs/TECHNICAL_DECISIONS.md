# Tomato Live: Technical Decisions

**Status:** The owner asked to start building on 2026-12-24 without objecting to the recommendations, so the recommended defaults are in use. D-01 (own repository), D-02 (Spring Boot 4.1) and D-03 (no PostGIS) are implemented. D-04 (Gemini) and D-05 (Render and Supabase) are settled by the owner. Confirmation of D-06 (order body) is still open.

Decisions marked **Needs you** depend on information or preferences only the project owner has. For the rest, a general approval of the recommendations is enough. Detailed algorithm and schema design still belongs to Prompts 03 to 05.

## 1. Decisions that need the owner

### D-01 Git repository (Needs you)
- **Question:** Where does this project's history live?
- **Finding:** `/home/lol/Tomato` sits inside a git repository rooted at the home directory. Its only commit belongs to another project, and there is no remote. `.ssh`, `.gnupg` and shell history appear there as untracked files.
- **Impact:** `git add .` run from the home directory could commit private keys. Commits and CI would mix projects.
- **Recommended:** Run `git init` inside `/home/lol/Tomato` before any code. This leaves the home repository untouched. Decide separately whether that one should exist.
- **Alternative:** Clone or create the project elsewhere.

### D-02 Framework version (Needs you)
- **Question:** The brief says Spring Boot 3.x. Free support for 3.5, the last 3.x line, ended on 30 June 2026.
- **Impact:** A new project on 3.x starts without free security fixes and faces a major upgrade.
- **Recommended:** Java 21, Spring Boot 4.1.x, Spring AI 2.0.x, springdoc 3.x. Spring documents Spring AI 2.0 as supporting Boot 4.0 and 4.1. Confirm exact patch versions in the first task.
- **Alternative:** Boot 3.5.16, Spring AI 1.1.x, springdoc 2.8.x. More tutorials match it, which helps beginners, but it has no free security updates.
- **Sources:** [Boot 3.5.16](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/), [3.5 end of life](https://endoflife.ai/spring-boot/3.5) (third party), [Boot 4.1](https://spring.io/blog/2026/06/10/spring-boot-4/), [Spring AI 2.0](https://spring.io/blog/2026/06/12/spring-ai-2-0-0-GA-available-now/).

### D-03 PostGIS (Needs you)
- **Question:** The stack lists both PostGIS and Redis GEO. Are both needed?
- **Recommended:** Use Redis GEO for finding riders and plain PostgreSQL for everything else. M3 accepts Redis GEO *or* PostGIS, and no requirement needs geographic SQL.
- **Trade-off:** One less thing to learn and run. If zones or polygons are needed later, PostGIS can be added by migration.
- **Alternative:** Use the PostGIS image from the start.

### D-04 AI provider (Settled: Gemini)
- **Question:** Which provider and model, and who supplies the key and pays?
- **Impact:** M7 (10 points) needs a working key in the evaluation deployment.
- **Recommended:** Keep it configurable through `AI_PROVIDER_API_KEY` and `AI_MODEL`, and choose the provider before Phase 7.
- **Outcome:** Gemini, default model `gemini-3.8-flash` (stable, with a free tier and no announced shutdown on 2026-12-24). The owner still has to supply a key; until then answers come from templates.

### D-05 Deployment target (Settled)
- **Question:** Where will the evaluator reach the application?
- **Impact:** The application, PostgreSQL, Redis and RabbitMQ must all run, and SSE needs a host that does not buffer or cut long connections. Small free plans may not suffice.
- **Recommended:** One small virtual machine running Docker Compose behind HTTPS.
- **Alternative:** A platform host with managed services.
- **Outcome:** The alternative, chosen by the owner: Render for the application and Redis, Supabase for PostgreSQL, and only free plans. Render has none for RabbitMQ, so that runs at CloudAMQP. See the [deployment guide](deployment/DEPLOYMENT.md).

### D-06 Create-order body and prices (Needs you)
- **Question:** What does the evaluator send to `POST /api/orders`, and where do prices come from?
- **Impact:** The highest contract risk. If order creation fails, dispatch, tracking, payment and support cannot be evaluated either.
- **Recommended:** First check the original assignment for a sample request. Without one, use `restaurant_id`, `items[].menu_item_id`, `quantity`, with server-side menu prices.
- **Alternatives:** (a) Also accept items by `name` when they match the restaurant's menu. (b) Accept a client `price` for evaluation restaurants only. This is most tolerant but breaks the rule against trusting client totals, so it needs explicit approval.

## 2. Contract and business rules

| ID | Question | Recommended default | Alternatives | Impact |
|---|---|---|---|---|
| D-07 | The contract has no reject endpoint, but M4 requires rejection | Add `POST /api/riders/{id}/offers/{offerId}/reject` | Expiry only | An addition; no fixed endpoint changes |
| D-08 | Auth paths and token format are not given | `/api/auth/register`, `/api/auth/login`; Bearer JWT; admin created by configuration, never by public registration | Other paths | Actor-hook tokens must use the same format |
| D-09 | Several bodies, SSE events and error codes are not given | As in the [contract checklist](API_CONTRACT_CHECKLIST.md); `snake_case` JSON, matching `offer_id` and `rider_capacity` | camelCase | Evaluator compatibility |
| D-10 | Who may make each transition, and when can orders be cancelled? | The table in [requirements section 6](PROJECT_REQUIREMENTS.md#6-order-states). No cancellation after pickup. Paid cancellations get a mock refund | Let customers cancel until `READY` | Refund and capacity logic |
| D-11 | Idempotency details | Key is scoped per customer; same key with a different body returns 422; a missing key is allowed | Require the key (400) | Requiring it could break a caller that omits it |
| D-12 | Webhook details | Tolerance 300 s each way; duplicates return 200; wrong amount returns 422 and leaves payment pending; failure type `payment.failed`; success after failure is honoured; success for a cancelled order is recorded and refunded | Tighter tolerance | Security against clock drift |

## 3. Ambiguity register

The twelve questions Prompt 02 asks to be investigated, plus two found during analysis.

| Question | Impact | Recommended default | Alternative | Decision |
|---|---|---|---|---|
| Is payment before restaurant acceptance? | Order gating | Yes. M6 is explicit | None | Settled by the brief |
| Webhook delivered twice? | Double effects | Unique event ID; second returns 200 with no effect. A *different* event ID for a paid order also changes nothing | None | D-12 |
| Acceptance races with expiry? | Two riders for one order | Both lock the same rows; the first to commit wins. Accept also checks `expires_at` with the database clock | None safe | D-13 |
| Several outstanding offers per rider? | Burst throughput | Yes, up to free capacity. One order has only one pending offer at a time | One offer per rider: simpler, slower | D-13 |
| Does capacity include pending offers? | Overbooking | Yes: `active + reserved ≤ capacity` | Count accepted only: a rider may accept and then be refused | D-13 |
| When is capacity reserved and released? | Leaked slots | Reserved with the offer; becomes active on accept; released on reject, expiry, cancel or delivery | None | D-13 |
| Which cancellations are allowed? | State machine | See D-10 | See D-10 | D-10 |
| Rider disconnects after assignment? | Stuck orders | Keep the assignment, mark tracking stale, alert operations. No automatic reassignment, since the rider may hold the food | Reassign before pickup after a timeout | D-14 |
| ETA when the rider is stationary? | Misleading ETA | Distance divided by a configured average speed, so it holds steady and never becomes infinite | Rider's measured speed | D-15 |
| No rider available? | Lost orders | Stay `READY`; retry with backoff; earlier non-responders become eligible again after a cooldown; flag for operations | Cancel after a limit | D-13 |
| Outbox recovery after a crash? | Lost dispatch | Unpublished rows are picked up on restart; duplicates are expected and harmless | None | D-17 |
| Tracking ownership check? | Location leak | Check order ownership on connect, before the first event; close when the order or token ends | None | D-08 |
| Exactly 60 s of silence: online or offline? | Boundary test | Offline at 60 s. M3 says "silent for 60 seconds become offline"; section 4.3 says "no older than 60 seconds" is eligible. The mandatory requirement wins | Eligible at exactly 60 s | D-14 |
| How far away may a rider be? | Who gets offers | "Configured radius" has no value in the brief: 5 km default, configurable | Widening radius | D-13 |

## 4. Architecture choices

| ID | Decision | Reason | Trade-off |
|---|---|---|---|
| D-13 | Offers are sequential and reserve capacity. PostgreSQL guarantees safety through conditional updates, row locks taken in a fixed order (order, offer, rider) and partial unique indexes | Works across several application instances; Redis locks alone do not | An ignored offer holds a slot for 30 s |
| D-14 | Live location and last-seen time are kept in Redis, stamped with server time | Avoids constant PostgreSQL writes, and avoids pings competing for the locked rider row | After a Redis loss, riders are invisible until their next ping, about 5 s |
| D-15 | ETA is straight-line distance times a road factor, divided by average speed, labelled as an estimate. Before pickup it covers rider → restaurant → customer | Simple and testable | Not real road time |
| D-16 | The AI only phrases facts returned by backend tools. If it fails, a fixed template answers from the same facts | Tracking questions still work during an AI outage | Fallback wording is plainer |
| D-17 | An outbox table is polled with `FOR UPDATE SKIP LOCKED`, then published to RabbitMQ with confirms | An order change and its event cannot be separated by a crash | A small polling delay |
| D-18 | Offer expiry: a database sweep about every second finds expired offers | Survives restarts and cannot expire the wrong offer. The accept check enforces the exact 30 s regardless | Next offer can start about 1 s late. Prompt 04 must compare it with RabbitMQ delay queues |
| D-19 | Each server holds its own SSE connections in memory. Every server receives all order events (RabbitMQ) and rider movements (Redis pub/sub) | Several servers work without sticky sessions, at little extra cost | Every server handles every ping. The SSE connection target is undefined in the brief |
| D-20 | Every endpoint has two addresses, `/api/v1/…` and `/api/…`. The second always means version 1 | A later version can change answers without breaking callers. The brief fixes the addresses without a version | Each controller names both. A test fails if one is missing |

### Notes from Phase 1

- A restaurant or rider has the same ID as its user account, so the token's subject is the ID used in URLs.
- Tokens last 12 hours (`JWT_TTL`). Disabling an account blocks login but does not cancel tokens already issued.
- `near` is used to place restaurants and riders, each within about 1 km.

### Notes from Phase 2

- The proposed order body (D-06) is in use but unconfirmed. It is defined only in `OrderDtos.CreateOrderRequest`.
- An idempotency key matches on the meaning of the order (restaurant, item quantities, location), not on JSON formatting.
- A replay returns the order as it is now, so its status may have moved on.

### Notes from Phase 3

- The webhook locks the order row before the payment, the same order as cancellation, so the two cannot race or deadlock.
- A refused event (wrong amount, unknown order) does not use up its event ID, so a corrected delivery can succeed.
- Paying a cancelled order records the payment and then a refund. The refund is a record only, because the provider is a mock.
- Webhook bodies are limited to 64 KB.

### Notes from Phase 4

- Riders made by the actors hook start online, as if each had just sent one ping. Without further pings they go offline after 60 seconds.
- Latitude is limited to 85 degrees either way, because Redis GEO cannot index beyond that.
- An offline rider's last position is kept for 10 minutes so tracking can show it as stale.
- If Redis is down, location pings return 503 and ordering continues to work.
- Measured on the development laptop on 2026-12-24, with client and server on the same machine: 1,000 riders at 200 pings per second for 10 seconds, no errors, p95 4 ms. This is not a production figure.

### Notes from Phase 5

- Every dispatch change locks the order row first, then at most one rider row. Redis and RabbitMQ are never called while a lock is held.
- A rider who declines or ignores an order is not offered it again for 60 seconds. If no one else is free, they are asked again after that.
- With no rider available, an order is retried after 1, 2, 4 and then every 8 seconds.
- An order that is `READY` for 60 seconds with nothing working on it is picked up again by a sweep, so a dead-lettered message cannot lose an order.
- Failing messages move to the queue `dispatch.requests.dead` after three attempts. Nothing reads that queue automatically.
- Measured on the development laptop on 2026-12-24: 100 orders in 10 seconds with 60 riders, and RabbitMQ stopped partway. All 100 were delivered, with no double assignment and no overbooking. Outside the outage, dispatch created the first offer in 0.12 s on average. This is not a production figure.

### Notes from Phase 6

- A trigger only says that something changed. The server then compares the current facts with what each viewer was last told and sends the difference, so lost or repeated triggers do no harm. A refresh every 15 seconds repairs anything missed.
- The ETA assumes 20 km/h (`TRACKING_SPEED_KMH`) and roads 1.3 times longer than a straight line. Both are guesses, not calibrated. Food preparation and rider search time are not included.
- There is no replay with `Last-Event-ID`. Reconnecting gives a new snapshot.
- The application starts without Redis or RabbitMQ and connects when they appear.
- Checked live on 2026-12-24 with two servers on the development laptop: status changes made on one reached a customer on the other in about 0.2 s. With 1,000 streams and 100 pings per second, all 3,000 location events arrived, p95 7 ms. This is not a production figure.

### Notes from Phase 7

- Details are in [AI support design](ai/AI_SUPPORT_DESIGN.md), [tool catalog](ai/TOOL_CATALOG.md) and [delay classification](ai/DELAY_CLASSIFICATION.md).
- Tools take no order ID. The brief shows one, but fixing the order in the request removes the risk of the model choosing another.
- Delays are calculated when asked instead of being stored in a `delay_reasons` table.
- What counts as late is an assumption, because the brief gives no promised delivery time.
- Spring AI 2.0.4 is used as a plain library. Its starter is meant to configure the model at startup, and the application must start without a key.
- Checked live on 2026-12-24 on the development laptop with 100,000 synthetic orders: the delay report took about 2 s, and 2,000 template answers at 20 at once had p95 53 ms. This is not a production figure. No real Gemini answer has been tested.

### Notes from Phase 8

- The contract check creates its actors at a random place on the map. Otherwise riders still online from another run could be offered its orders.
- When two registrations with one email raced, the database driver wrote the refused row, including the password hash, to the log. `logServerErrorDetail: false` stops that, and a test guards it.
- On Supabase the tables are in the schema `tomato`, because Supabase gives its public web API full rights to new tables in `public`. Checked on the real project: the API's roles cannot enter our schema.
- On half a CPU, Java's optimizing compiler does more harm than good. Leaving it out cut the start from 35 to 17 seconds, peak memory from 487 to 391 MB, and the slowest 5% of orders just after a start from 1.9 to 0.11 seconds.
- Asking for open offers no longer opens a transaction. It is the most frequent request, and the commit doubled its trips to the database.
- RabbitMQ may lose its data. In a test it was wiped while five orders were waiting; all five were offered to riders one second after it returned.
- Tests and Compose now use PostgreSQL 17 and RabbitMQ 4.4, as in production. RabbitMQ 3 no longer gets free updates. Local data of the older versions is still in the volumes `postgres-data` and `rabbitmq-data`.
- Checked on 2026-12-24: the image, limited like the Render server, passed all 44 contract checks against the owner's Supabase database from the development laptop. The temporary schema used for that has been removed. Nothing has been deployed to Render yet.
- On a bad internet connection, database connections went silent without closing, and the application waited for them forever. `socketTimeout: 20` ends that: with all connections frozen on purpose, the old version never recovered and the new one worked again after 20 seconds.
- The image contains an archive of loaded classes, made by a practice start during the build. On 0.1 CPU it cut a start from 84 to 55 seconds.

### Notes from the web app

| Choice | Why | Price |
|---|---|---|
| The browser talks only to the web app's own server, which keeps the token in an `HttpOnly` cookie and forwards a fixed list of requests | A script injected into a page cannot steal the token. The backend needs no CORS, and its test hook and webhook cannot be reached through the web app | Every request makes one more hop, and Vercel counts it |
| The web app reads the role from the token without checking the signature | The signing key stays on one server. The role only chooses the page; the backend checks every request | Someone who forges a cookie sees an empty page of another role |
| Every page is written on request, with a content security policy that allows only scripts carrying that visit's secret | The strictest policy Next.js supports without an experimental feature | Pages cannot be cached. They hold no data, so writing one is cheap |
| Lists ask again every 4 to 15 seconds; only the order page uses the live stream | The contract has a stream for one order, not for lists | Kitchens and riders see changes a few seconds late |
| Wrong passwords are counted per email, not per address | All web app users share Vercel's addresses | Someone can lock an email out for 15 minutes. Tokens already given keep working |
| Dishes get a photo by the words in their name (`web/lib/photos.ts`), from 181 photos kept in `web/public/food` | Every menu has photos at once, without uploads to store and check. No other website learns who looks at which dish | The photo is an example, and the page footer says so. A dish no word fits shows an empty plate |
| Photos come from Wikimedia Commons and are named with author and licence on `/credits` | Their licences allow this use and ask for the credit | A new photo needs an entry in `web/lib/photo-credits.json`; a test checks that |
| Each photo exists in two sizes, shown by a plain image element | `next/image` writes inline styles, which the security policy blocks | A new photo needs both files; a test checks that |
| Prices are shown in rupees | The brief names no currency. Change it in one place, `web/lib/format.ts` | None |

Next.js needs TypeScript below 6.1 because of its lint rules, so version 6.0 is used and not 7.

## 5. Risks

| Risk | Likelihood | Effect | Response |
|---|---|---|---|
| Our guessed request bodies differ from the evaluator's | High | Severe | D-06, D-09: find the original assignment before Phase 2 |
| Private files committed through the home-directory repository | Medium | Severe | D-01 first |
| Capacity count drifts from reality | Medium | High | One transaction per change; check constraint; reconciliation query and test |
| Slow dispatch when riders ignore offers: each costs 30 s, so four ignored offers delay an order by 2 minutes | High | Medium | Inherent in the brief's sequential rule; measure it in the simulator |
| Burst exceeds rider capacity: 10 riders with capacity 2 can carry only 20 orders | High | Medium | Retry until slots free up; never drop an order |
| Webhook JSON parsed before signature check, changing the bytes | Medium | High | Read raw bytes first; test with odd whitespace |
| SSE buffered or cut by a proxy | Medium | High | Heartbeats; test through the real deployment |
| Actors hook exposed publicly, issuing tokens to anyone | Medium | High | Off by default; 404 when off; turn off after evaluation |
| AI invents facts or follows injected instructions | Medium | High | Tools enforce ownership; validate answers; fallback (D-16) |

### Local machine checks

| Finding | Consequence |
|---|---|
| Java 21, Maven 3.9 and Docker 29.5 are installed | Enough to start |
| Port 6379 is in use by a local Valkey service | Publish the project's Redis on another host port |
| Docker 29.5 here accepts API 1.40 or newer; [Testcontainers 1.x is reported to use 1.32](https://github.com/spring-projects/spring-boot/issues/48104) | Use Testcontainers 2.0.2 or newer |
| 7.1 GB memory, about 1.9 GB available when checked | Run few containers at once; heavy load tests may need another machine |

## 6. Conflicts found inside the brief

1. **Document names.** Prompt 02 lists six files under `docs/requirements/`. The task request named four files under `docs/`. The four were created and contain the material of all six.
2. **Actors hook timing.** The brief places it in Phase 8, but it is the easiest way to create test users. The roadmap moves a basic version to Phase 1 and keeps full verification in Phase 8.
3. **Design before code.** Prompts 03 to 06 come before implementation in section 2. The roadmap keeps that order.
4. **60-second boundary** and **PostGIS with Redis GEO:** see section 3 and D-03.
