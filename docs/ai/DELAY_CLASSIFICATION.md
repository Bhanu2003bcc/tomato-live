# Delay Classification

Fixed rules over recorded times decide whether an order is late and which step was slow. No AI is involved, so there are no AI-predicted categories.

**What is known and what is not.** The slow step is measured. Why that step was slow is not recorded anywhere, so answers say so.

## Rules

An order is late when a step takes longer than its limit. If several do, the one furthest over its limit names the delay. A step in progress is measured up to now.

| Step | From, to | Limit | Category |
|---|---|---|---|
| Restaurant acceptance | Paid, accepted | 10 min | `RESTAURANT_PREPARATION_DELAY` |
| Preparation | Accepted, ready | 30 min | `RESTAURANT_PREPARATION_DELAY` |
| Rider search | Ready, rider assigned | 5 min | One of the three below |
| Pickup | Rider assigned, picked up | 15 min | `PICKUP_DELAY` |
| Delivery | Picked up, delivered | Estimated travel time + 10 min | `DELIVERY_DELAY` |
| Whole order | Paid, delivered | 60 min | `UNKNOWN`, only when no step is over its limit |

For a slow rider search:

- `RIDER_ACCEPTANCE_DELAY`: at least half the time was spent waiting for riders to answer offers.
- `RIDER_UNAVAILABLE`: most of the time there was no open offer, and searches found nobody.
- `SYSTEM_DELAY`: most of the time there was no open offer, and no failed search is recorded. Dispatch was not working on the order.

`TRAFFIC_DELAY` is never used, because nothing measures traffic. A slow trip is a `DELIVERY_DELAY`.

Unpaid and cancelled orders are not classified.

**The limits are assumptions.** The brief gives no promised delivery time. Change them under `tomato.support.limits` in `application.yml`.

## For operations

`GET /api/support/delays?hours=24` (admin; 1 to 168 hours) returns the number of late orders by category and the 100 longest delays. It is calculated when asked, from orders placed in that period, so it always follows the current rules and nothing separate has to be kept in step.

`rider_offers.failed_searches` keeps how many searches found nobody before each offer. Offers made before migration V6 show 0, so an old slow search may appear as `SYSTEM_DELAY`.
