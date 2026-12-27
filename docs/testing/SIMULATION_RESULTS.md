# Simulation results

Measured on 27 December 2026 with [the simulator](SIMULATOR_GUIDE.md). **100 riders and 300 orders in 2 minutes: all 300 delivered, none given to two riders.**

## Conditions

- A developer laptop (AMD Ryzen 5 7530U), not the deployed server. The server ran in a container limited to half a CPU and 512 MB, the size of Render's smallest paid plan.
- PostgreSQL, Redis, RabbitMQ and the simulator ran on the same laptop without those limits, so there was almost no network delay.
- Riders moved at 120 m/s so that whole deliveries fit into the run.

Do not read these numbers as the speed of the live site. An earlier test with the CPU, memory and database distance of the free plan delivered only 56 of 150 orders in time; see the [deployment guide](../deployment/DEPLOYMENT.md).

## Runs

| | Standard, warm server | Standard, just started | Full riders | Many refusals |
|---|---|---|---|---|
| Riders / orders / arrival time | 100 / 300 / 120 s | 100 / 300 / 120 s | 10 / 40 / 20 s | 100 / 100 / 40 s |
| Declined / ignored offers (setting) | 10% / 5% | 10% / 5% | 10% / 5% | 30% / 20% |
| Placed, paid, assigned | 300 | 300 | 40 | 100 |
| **Delivered** | **300** | **300** | **40** | **100** |
| **Orders given to two riders** | **0** | **0** | **0** | **0** |
| **Riders over capacity (2)** | **0** | **0** | **0** | **0** |
| Orders sent twice / duplicates created | 30 / 0 | 30 / 0 | 4 / 0 | 10 / 0 |
| Offers made | 354 | 351 | 46 | 206 |
| Declined / ignored | 37 / 17 | 32 / 19 | 4 / 2 | 69 / 37 |
| Ready until a rider saw the offer: average / 95% within | 0.63 s / 1.10 s | 6.97 s / 21.23 s | 10.17 s / 42.97 s | 0.62 s / 1.09 s |
| Ready until a rider accepted: average / 95% within | 2.45 s / 2.62 s | 9.45 s / 33.19 s | 12.28 s / 42.97 s | 12.31 s / 63.16 s |
| Requests / failed | 24,933 / 0 | 24,195 / 281 | 1,709 / 0 | 21,367 / 0 |
| Last delivery after | 183 s | 186 s | 112 s | 165 s |

The last two ran at the same time on the warm server. Riders look for offers once a second, and that wait is part of the times above.

## What the numbers show

- **A freshly started server is slow for about a minute.** All 281 failures were rider positions answered with 503 in the 25 seconds between 32 and 57 seconds after the container started: Redis answers were not processed within 2 s while Java was still warming up on half a CPU. Dispatch retried by itself and no order was lost. Wake the server and wait a minute before measuring or demonstrating it.
- **Full riders make orders wait, not fail.** 40 orders for 10 riders with room for 20 in total: the rest waited until a rider was free.
- **An ignored offer costs 30 seconds.** The next rider is asked only when the offer runs out. That is the price of asking one rider at a time.

## Checked in the database

After all runs, and a first trial with 30 orders:

- 770 orders, 770 assignments, no order with two riders, no rider over capacity;
- only legal status changes: `PLACED → ACCEPTED → READY → PICKED_UP → DELIVERED`;
- no unsent events, both dispatch queues empty, no server restart;
- 769 orders delivered. The remaining one belongs to the trial, which stopped waiting after 70 s while the rider was on the way.

## Not tested

- The deployed server, and distance between server and database.
- Riders going offline during a run, a slow network, and stopping Redis, RabbitMQ or the server under load (roadmap 9.3).
- An offer accepted after it ran out: it did not occur in these runs. Ignored offers were never answered late.
