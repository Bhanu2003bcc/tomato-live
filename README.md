# Tomato Live

Food ordering, asynchronous rider dispatch and live tracking.

- **Server:** Java 21, Spring Boot 4.1, PostgreSQL, Redis, RabbitMQ.
- **Web app** for customers, restaurants, riders and admins: [`web/`](web/README.md), Next.js.

**Progress:** see the [roadmap](docs/IMPLEMENTATION_ROADMAP.md). Requirements and decisions are in [docs/](docs/).

## System design

![Browsers use the web app on Vercel. The web app, the evaluator and the payment provider call one Spring Boot application on Render. It keeps orders in PostgreSQL, sends events through RabbitMQ, finds riders in Redis and streams their positions back.](docs/system-design.svg)

All parts can read PostgreSQL; the drawing shows only what moves an order along. The numbers follow one order:

1. The customer places an order. The order and a note of the event are saved together, so neither can exist without the other. A signed message from the payment provider marks it as paid, and only then can the restaurant accept it.
2. The event sender looks for new notes every 0.2 seconds.
3. It passes them to RabbitMQ and tries again until RabbitMQ confirms.
4. When the restaurant marks the order `READY`, that message starts dispatch. No customer or restaurant waits for this.
5. Dispatch asks Redis which riders are online within 5 km, the nearest first.
6. It saves an offer for one rider, who has 30 seconds to accept. After that, or if they decline, the next rider is asked.
7. Live tracking hears of every rider movement from Redis and every order change from RabbitMQ, and streams both to the customer's page.

PostgreSQL holds the truth. If Redis or RabbitMQ is lost, no order is lost: riders send their position again within seconds, and unsent events wait in the database. The reasons behind each choice are in the [decisions](docs/TECHNICAL_DECISIONS.md), the order states in the [requirements](docs/PROJECT_REQUIREMENTS.md#6-order-states).

## API versions

Every address starts with `/api/v1`, for example `POST /api/v1/orders`. The same address without a version, `POST /api/orders`, also works and always means version 1, because the assignment names the endpoints that way. `/docs` lists both.

Additions, such as a new field, stay in version 1. A change that would break a caller becomes `/api/v2` beside it.

## Run locally

Needs Java 21 and Docker.

```bash
cp .env.example .env        # then fill in the passwords, JWT_SECRET and WEBHOOK_SECRET
docker compose up -d --wait
./mvnw spring-boot:run
```

Or run everything in Docker, without Java, instead of the last two commands:

```bash
docker compose --profile app up -d --build --wait
```

- API documentation: http://localhost:8080/docs
- Health: http://localhost:8080/actuator/health

Accounts: register through `POST /api/v1/auth/register`. An admin is created at startup when `ADMIN_EMAIL` and `ADMIN_PASSWORD` are set. `EVAL_ENABLED=true` turns on `POST /api/v1/eval/actors`, which gives out tokens freely, so use it only for evaluation.

To pay for an order locally, call `POST /api/v1/payments/mock/{orderId}` with `{"succeed": true}`. It needs `MOCK_PAYMENTS_ENABLED=true` and sends a signed event through the real webhook. Set `MOCK_WEBHOOK_URL` if the application does not run on port 8080.

### The web app

Needs Node 26 and the server from above, with `MOCK_PAYMENTS_ENABLED=true` for paying.

```bash
cd web
cp .env.example .env.local
npm ci --ignore-scripts
npm run dev                 # http://localhost:3000
```

## AI support (optional)

`POST /api/v1/support/ask` works without AI, using template answers. To let Gemini phrase them, create a key at https://aistudio.google.com/apikey, put it in `.env` as `AI_PROVIDER_API_KEY` and restart. See the [design](docs/ai/AI_SUPPORT_DESIGN.md) for what is sent to Google.

## Test

```bash
./mvnw verify
```

Tests start their own PostgreSQL, Redis and RabbitMQ in Docker; Compose does not need to be running.

To check a running server from the outside, the way an evaluator would (it needs `EVAL_ENABLED=true`):

```bash
WEBHOOK_SECRET=... python3 scripts/contract_check.py http://localhost:8080
```

To load it with 100 moving riders and 300 orders in 2 minutes, and replay the result on a map (same settings needed):

```bash
WEBHOOK_SECRET=... python3 scripts/simulator/simulate.py http://localhost:8080
```

On a server limited to half a CPU, all 300 orders were delivered and none went to two riders. See the [results](docs/testing/SIMULATION_RESULTS.md) and the [guide](docs/testing/SIMULATOR_GUIDE.md).

The web app has its own tests; see [its README](web/README.md#test).

## Deploy

The server runs on Render ([render.yaml](render.yaml)), the database on Supabase and the web app on Vercel. Follow the [deployment guide](docs/deployment/DEPLOYMENT.md).
