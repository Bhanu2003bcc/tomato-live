# Deployment

The evaluation server runs on [Render](https://render.com), with its database on [Supabase](https://supabase.com). [`render.yaml`](../../render.yaml) describes the servers, so nothing has to be set up by hand except the secrets.

```mermaid
flowchart LR
    U[Evaluator] -->|HTTPS| A
    subgraph Render, Frankfurt
        A[tomato-live<br>web service] --> Q[RabbitMQ<br>private service]
        A --> R[Redis<br>Key Value]
    end
    A -->|TLS, certificate checked| D[(Supabase<br>PostgreSQL)]
```

| Part | Plan | Price per month (2026-12-24) |
|---|---|---|
| Application | `0.5c-512mb` | $7 |
| RabbitMQ | `0.5c-512mb` | $7 |
| Redis (Render Key Value) | Free | $0 |
| Database (Supabase) | Free | $0 |

Render's free web plan is not suitable: it sleeps after 15 minutes without requests, and dispatch sleeps with it.

## First deployment

### 1. Create the database in Frankfurt

In Supabase, create a project in **Central EU (Frankfurt)** and let it generate a password. A project's region cannot be changed later, and every request makes several trips to the database, so the distance matters:

| Database in | Time per trip | Place an order | Food ready until a rider is asked |
|---|---|---|---|
| Frankfurt | about 2 ms | 0.03 s (0.06 s) | 0.16 s (0.25 s) |
| Ireland | about 26 ms | 0.27 s (0.38 s) | 0.57 s (0.74 s) |

Middle value, with the slowest 5% above the number in brackets. Measured on 2026-12-24 on a laptop with Render's limits (half a CPU, 512 MB) and simulated distances: 150 orders in one minute with 100 riders. All were delivered. These are not measurements of Render.

### 2. Create the servers

1. In Render, choose **New → Blueprint** and pick this repository.
2. Enter the values below. In Supabase, **Connect → Session pooler** shows the host and username. The direct connection does not work from Render, because it needs IPv6.
3. Choose **Apply**. The first deployment takes several minutes.

| Name | Value |
|---|---|
| `DATABASE_URL` | `jdbc:postgresql://HOST:5432/postgres?sslmode=verify-full&sslrootcert=/app/supabase-ca.crt`, with the pooler's host. Do not add the username or password here |
| `DATABASE_USERNAME` | `postgres.` followed by the project's reference |
| `DATABASE_PASSWORD` | The database password |
| `WEBHOOK_SECRET` | The evaluation secret from section 0 of `TOMATO_LIVE_AGENT_PROMPTS.md` |
| `EVAL_ENABLED` | `true` |

Render creates the passwords for RabbitMQ and for signing tokens itself. The application creates its tables at the first start.

### 3. Check it

```bash
WEBHOOK_SECRET=... python3 scripts/contract_check.py https://YOUR-APP.onrender.com
```

It must end with `0 failed`. Only then is the deployment verified. The API documentation is at `/docs`.

### 4. After the evaluation

Set `EVAL_ENABLED` to `false` in Render, because while it is on, anyone can create accounts with tokens. To stop paying, delete the application and RabbitMQ in Render.

## Settings

Local settings live in `.env`, which git ignores; [`.env.example`](../../.env.example) is the template. Production settings live in Render. Neither reads the other.

| Name | Required | Meaning |
|---|---|---|
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Yes | PostgreSQL |
| `DATABASE_SCHEMA` | No, `public` | Schema for the tables. On Supabase use another one, because its web API can reach `public` |
| `DATABASE_POOL_SIZE` | No, 10 | Connections per running copy. Supabase's free plan allows 15 in total, and a deployment briefly runs two copies |
| `REDIS_URL`, or `REDIS_HOST` and `REDIS_PORT` | Yes | Redis or Valkey |
| `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME`, `RABBITMQ_PASSWORD` | Yes | RabbitMQ |
| `JWT_SECRET` | Yes | Signs tokens; at least 32 characters. Changing it signs everyone out |
| `WEBHOOK_SECRET` | Yes | Shared with the payment provider |
| `EVAL_ENABLED` | No, `false` | Turns on `POST /api/eval/actors` |
| `MOCK_PAYMENTS_ENABLED` | No, `false` | Lets customers pay without money. Development only |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | No | Creates an admin account at startup |
| `AI_PROVIDER_API_KEY`, `AI_MODEL` | No | Gemini. Without a key, support answers come from templates |
| `JAVA_TOOL_OPTIONS` | No | Java options; see the comment in `render.yaml` |

To add an optional one, use **Environment** on the application's page in Render.

## Updating

Every push to `main` is deployed once CI passes. Render starts the new version next to the old one and switches when the new one is ready. A version that does not become ready is dropped, and the old one keeps running.

- Both versions use the same database for a short time, so a migration must not remove or rename anything the old version still uses. Do that in a later release.
- **Rollback** in Render restores the previous version of the application, but not of the database.
- Tokens stay valid across deployments. Live tracking connections end, and clients reconnect.

## If something is down

| Down | What still works |
|---|---|
| RabbitMQ | Ordering and payment. Offers start again when it returns, even if it lost all its data |
| Redis | Ordering and payment. Rider positions return 503, and dispatch waits |
| Gemini | Everything; support uses templates |
| Database | Nothing |

`/actuator/health` returns 503 if any of the first two or the database is unreachable. Render watches `/actuator/health/readiness` instead, so a RabbitMQ or Redis failure does not restart the application.

## Limits of this setup

- One copy of the application on half a CPU. It is sized for the evaluation, not for 50,000 orders a day.
- Supabase's free plan holds 500 MB.
- The certificate in `deploy/supabase-ca.crt` is Supabase's own and is valid until 26 April 2031.
