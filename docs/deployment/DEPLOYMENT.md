# Deployment

The web app runs on [Vercel](https://vercel.com). The server runs on [Render](https://render.com), with its database on [Supabase](https://supabase.com) and RabbitMQ on [CloudAMQP](https://www.cloudamqp.com). Everything uses a free plan. [`render.yaml`](../../render.yaml) describes the Render part, and [`web/vercel.json`](../../web/vercel.json) the Vercel part.

```mermaid
flowchart LR
    U[Browsers] -->|HTTPS| W[Web app<br>Vercel, Singapore]
    W -->|HTTPS| A
    E[Evaluator] -->|HTTPS| A
    subgraph Render, Singapore
        A[tomato-live<br>web service] --> R[Redis<br>Key Value]
    end
    A -->|TLS, certificate checked| Q[RabbitMQ<br>CloudAMQP]
    A -->|TLS, certificate checked| D[(PostgreSQL<br>Supabase)]
```

## What the free plans can carry

| | Simulated on a laptop with 0.1 CPU, 512 MB and a database 70 ms away |
|---|---|
| Waking up after 15 minutes without requests | About 55 seconds; the first visitor waits |
| 20 riders and 32 orders a minute | All delivered. 0.7 s to place an order, 1.2 s until a rider is asked |
| 100 riders and 150 orders a minute | Overloaded: 56 of 150 delivered in the time given. No order went to two riders |

These are not measurements of Render. The heavy load needs two changes: the plan `0.5c-512mb` ($7 a month on 2026-12-24) in `render.yaml`, and a database in Render's own city. With both, simulated at 2 ms, all 150 were delivered and an order took 0.03 s. The bigger server alone was not enough (76 of 150), because each order needs many trips to the database.

## First deployment

### 1. Create RabbitMQ

In CloudAMQP, create an instance with the free plan **Little Lemur** in **AP-SouthEast-1 (Singapore)**. No payment card is needed. Copy its **AMQP URL** and make sure it starts with `amqps://`, which means encrypted.

### 2. Create the database

In Supabase, **Connect → Session pooler** shows the host and username. The direct connection does not work from Render, because it needs IPv6.

### 3. Create the server

1. In Render, choose **New → Blueprint** and pick this repository.
2. Enter the values below and choose **Apply**. The first deployment takes several minutes.

| Name | Value |
|---|---|
| `DATABASE_URL` | `jdbc:postgresql://HOST:5432/postgres?sslmode=verify-full&sslrootcert=/app/supabase-ca.crt`, with the pooler's host. Do not add the username or password here |
| `DATABASE_USERNAME` | `postgres.` followed by the project's reference |
| `DATABASE_PASSWORD` | The database password |
| `RABBITMQ_URL` | The AMQP URL from step 1 |
| `WEBHOOK_SECRET` | The evaluation secret from section 0 of `TOMATO_LIVE_AGENT_PROMPTS.md` |
| `EVAL_ENABLED` | `true` |
| `MOCK_PAYMENTS_ENABLED` | `true`, so that customers can pay in the web app. No real money moves |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Your own choice, for the admin panel. Choose a long password, at most 72 characters. They count only while no account has that email, so changing the password here later has no effect |

Render creates the secret for signing tokens itself. The application creates its tables at the first start. Render allows one free Redis per workspace, so an existing one has to go first.

### 4. Check it

```bash
WEBHOOK_SECRET=... python3 scripts/contract_check.py https://YOUR-APP.onrender.com
```

It must end with `0 failed`. Only then is the deployment verified. The API documentation is at `/docs`.

### 5. Put the web app online

1. Sign in to [Vercel](https://vercel.com) with the GitHub account that owns this repository. On the free Hobby plan, [only commits by the owner are deployed](https://vercel.com/docs/deployments/troubleshoot-project-collaboration), and Hobby is for personal, non-commercial use.
2. Choose **Add New → Project** and import this repository.
3. Set **Root Directory** to `web`. Vercel recognises Next.js by itself; leave the build settings as they are.
4. Under **Environment Variables**, add `BACKEND_URL` with the Render address, such as `https://YOUR-APP.onrender.com`. It must start with `https://`. Do not give it a name starting with `NEXT_PUBLIC_`.
5. Choose **Deploy**.

Then check it:

1. Open the address. If the server was asleep, a black bar says that it is starting.
2. Create a restaurant account, set its place on the map and add a dish.
3. In a private window, create a customer account and order from it. Paying shows "This is a demo".
4. On a phone, create a rider account near the restaurant and turn on **Take deliveries**. Without a phone, use a third private window and **Set my position on the map**.
5. Accept and finish the order in the kitchen, accept the offer as the rider, and watch the rider on the customer's page.
6. Sign in with the admin account and open the overview.

Vercel deploys every push to `main` again. A changed variable takes effect with the next deployment.

Connecting another repository under **Settings → Git** deploys nothing by itself: the old website stays until the next push to `main`. **Redeploy** on an old deployment builds its old code again, so push instead.

### 6. During and after the evaluation

- Open the address a few minutes before anyone uses it, so nobody waits for it to wake up.
- Afterwards set `EVAL_ENABLED` to `false` in Render, because while it is on, anyone can create accounts with tokens.

## Settings

Local settings live in `.env`, which git ignores; [`.env.example`](../../.env.example) is the template. Production settings live in Render. Neither reads the other.

| Name | Required | Meaning |
|---|---|---|
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Yes | PostgreSQL |
| `DATABASE_SCHEMA` | No, `public` | Schema for the tables. On Supabase use another one, because its web API can reach `public` |
| `DATABASE_POOL_SIZE` | No, 10 | Connections per running copy. Supabase's free plan allows 15 in total, and a deployment briefly runs two copies |
| `REDIS_URL`, or `REDIS_HOST` and `REDIS_PORT` | Yes | Redis or Valkey |
| `RABBITMQ_URL`, or `RABBITMQ_HOST`, `RABBITMQ_PORT`, `RABBITMQ_USERNAME` and `RABBITMQ_PASSWORD` | Yes | RabbitMQ |
| `JWT_SECRET` | Yes | Signs tokens; at least 32 characters. Changing it signs everyone out |
| `WEBHOOK_SECRET` | Yes | Shared with the payment provider |
| `EVAL_ENABLED` | No, `false` | Turns on `POST /api/eval/actors` |
| `MOCK_PAYMENTS_ENABLED` | No, `false` | Lets customers pay without money. Development only |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | No | Creates an admin account at startup |
| `AI_PROVIDER_API_KEY`, `AI_MODEL` | No | Gemini. Without a key, support answers come from templates |
| `JAVA_TOOL_OPTIONS` | No | Java options; see the comment in `render.yaml` |

To add an optional one, use **Environment** on the application's page in Render.

The web app has one setting, `BACKEND_URL`, in Vercel under **Settings → Environment Variables**. Locally it is in `web/.env.local`, with [`web/.env.example`](../../web/.env.example) as the template.

## Updating

Every push to `main` is deployed once CI passes. Render starts the new version next to the old one and switches when the new one is ready. A version that does not become ready is dropped, and the old one keeps running.

- Both versions use the same database for a short time, so a migration must not remove or rename anything the old version still uses. Do that in a later release.
- A single database statement may take 20 seconds (`socketTimeout`), in migrations too.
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

- One small copy of the application. It is sized for a demonstration, not for 50,000 orders a day.
- Vercel's free plan allows [a million requests to the web app's server a month](https://vercel.com/docs/plans/hobby). A kitchen's open page makes about 720 an hour, and a rider on delivery about 1,800. One restaurant and one rider working 8 hours a day use about 600,000 a month, so this is enough for a demonstration only.
- The map images come from OpenStreetMap's public servers, whose [rules](https://operations.osmfoundation.org/policies/tiles/) allow light use only. A real service needs a paid map provider; the address is in `web/components/map.tsx` and `web/proxy.ts`.
- CloudAMQP's free plan allows a million messages a month and deletes an instance that was unused for two months.
- Supabase's free plan holds 500 MB.
- The certificate in `deploy/supabase-ca.crt` is Supabase's own and is valid until 26 April 2031.
