# Tomato Live

Backend for food ordering, asynchronous rider dispatch and live tracking. Java 21, Spring Boot 4.1, PostgreSQL, Redis, RabbitMQ.

**Progress:** see the [roadmap](docs/IMPLEMENTATION_ROADMAP.md). Requirements and decisions are in [docs/](docs/).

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

Accounts: register through `POST /api/auth/register`. An admin is created at startup when `ADMIN_EMAIL` and `ADMIN_PASSWORD` are set. `EVAL_ENABLED=true` turns on `POST /api/eval/actors`, which gives out tokens freely, so use it only for evaluation.

To pay for an order locally, call `POST /api/payments/mock/{orderId}` with `{"succeed": true}`. It needs `MOCK_PAYMENTS_ENABLED=true` and sends a signed event through the real webhook. Set `MOCK_WEBHOOK_URL` if the application does not run on port 8080.

## AI support (optional)

`POST /api/support/ask` works without AI, using template answers. To let Gemini phrase them, create a key at https://aistudio.google.com/apikey, put it in `.env` as `AI_PROVIDER_API_KEY` and restart. See the [design](docs/ai/AI_SUPPORT_DESIGN.md) for what is sent to Google.

## Test

```bash
./mvnw verify
```

Tests start their own PostgreSQL, Redis and RabbitMQ in Docker; Compose does not need to be running.

To check a running server from the outside, the way an evaluator would (it needs `EVAL_ENABLED=true`):

```bash
WEBHOOK_SECRET=... python3 scripts/contract_check.py http://localhost:8080
```

## Deploy

[render.yaml](render.yaml) describes the servers on Render, with the database on Supabase. Follow the [deployment guide](docs/deployment/DEPLOYMENT.md).
