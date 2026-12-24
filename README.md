# Tomato Live

Backend for food ordering, asynchronous rider dispatch and live tracking. Java 21, Spring Boot 4.1, PostgreSQL.

**Progress:** see the [roadmap](docs/IMPLEMENTATION_ROADMAP.md). Requirements and decisions are in [docs/](docs/).

## Run locally

Needs Java 21 and Docker.

```bash
cp .env.example .env        # then fill in the passwords and JWT_SECRET
docker compose up -d --wait
./mvnw spring-boot:run
```

- API documentation: http://localhost:8080/docs
- Health: http://localhost:8080/actuator/health

Accounts: register through `POST /api/auth/register`. An admin is created at startup when `ADMIN_EMAIL` and `ADMIN_PASSWORD` are set. `EVAL_ENABLED=true` turns on `POST /api/eval/actors`, which gives out tokens freely, so use it only for evaluation.

## Test

```bash
./mvnw verify
```

Tests start their own PostgreSQL in Docker; Compose does not need to be running.
