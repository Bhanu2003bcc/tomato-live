# Tomato Live web app

Screens for customers, restaurants, riders and admins. Next.js, TypeScript, Tailwind CSS.

How to start it is in the [main README](../README.md#the-web-app), how to put it on Vercel, which builds this folder after every push to `main`, in the [deployment guide](../docs/deployment/DEPLOYMENT.md#5-put-the-web-app-online), and why it is built this way in the [decisions](../docs/TECHNICAL_DECISIONS.md#notes-from-the-web-app).

| Role | Pages |
|---|---|
| Everyone | `/`, `/sign-in`, `/sign-up`, `/credits` |
| Customer | `/restaurants`, `/restaurants/[id]`, `/orders`, `/orders/[id]` |
| Restaurant | `/kitchen`, `/kitchen/menu`, `/kitchen/history` |
| Rider | `/deliveries`, `/deliveries/history` |
| Admin | `/admin`, `/admin/orders`, `/admin/orders/[id]`, `/admin/riders`, `/admin/delays` |

## How a request travels

```mermaid
flowchart LR
    B[Page in the browser] -->|cookie| F["app/api: forwarding"]
    F -->|token| S[Tomato Live server]
```

1. `proxy.ts` runs before every page. It sends people to the page of their role and sets the content security policy.
2. Pages call `api()` from `lib/api.ts`. It only knows this app's own `/api`.
3. `app/api/[...path]` looks the request up in `lib/allowed.ts`. Anything not listed there gets 404. **A new backend request must be added to that list.**
4. `lib/backend.ts` refuses changes that other websites started, adds the token from the cookie and forwards the request to `/api/v1` of the backend.

## Folders

| Folder | Holds |
|---|---|
| `app/` | Addresses. Each page only names the component it shows |
| `components/` | Screens and their parts, each with its test next to it |
| `lib/` | Session, forwarding, live tracking, formatting |
| `e2e/` | Browser tests |
| `public/food/` | Photos of dishes, 640 × 480. `small/` holds each one again at 320 × 240 |

## Add a photo of a dish

1. Use a photo whose licence allows it. Save it as `public/food/<name>.webp` (640 × 480, under 110 KB) and `public/food/small/<name>.webp` (320 × 240, under 25 KB).
2. Add `<name>` and the words that dishes with this photo have in their name to `PHOTOS` in `lib/photos.ts`. A `~` before a word means: only if nothing else fits.
3. Add title, author, licence and source to `lib/photo-credits.json`.

`npm test` fails if one of these is missing.

## Test

```bash
npm test             # every screen and the forwarding, without a server
npm run lint
npm run types
```

The browser tests play complete orders with all roles and check every page for accessibility faults. They need the real server, started with `MOCK_PAYMENTS_ENABLED=true`, `ADMIN_EMAIL=admin@example.com` and `ADMIN_PASSWORD=admin-password`:

```bash
npx playwright install chromium     # once, or set CHROMIUM_PATH to an installed Chrome
npm run build
npm run e2e
```
