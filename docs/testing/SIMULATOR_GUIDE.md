# Simulator guide

`scripts/simulator/simulate.py` plays a busy evening against a running server through its public API, then writes a page that replays it. It needs Python 3.9 or newer and no packages.

## Run it

The server needs `EVAL_ENABLED=true`, and the simulator needs the server's `WEBHOOK_SECRET` to sign the payments.

```bash
WEBHOOK_SECRET=... python3 scripts/simulator/simulate.py http://localhost:8080
```

The standard run is 100 riders and 300 orders in 2 minutes, and takes about 3 minutes. Open `simulation-report.html` afterwards. The command ends with `PASSED` (exit code 0) or `FAILED` (exit code 1).

Every run creates real accounts and orders on that server. Use a local or test server, not one with customers.

## What happens

1. The server creates test riders, restaurants and customers around a random town. The town is new each time, so riders of an earlier run are out of range.
2. Riders come online, send their position every 5 s and look for offers every second.
3. Customers order at an even pace, each order with its own idempotency key. Every tenth order is sent twice at the same moment.
4. A signed webhook pays the order. The restaurant accepts it, cooks for 2 to 6 s and marks it ready.
5. Riders accept 85% of offers, decline 10% and ignore 5%. For every tenth order, the rider taps "accept" twice at the same moment.
6. The rider drives to the restaurant, then to the customer.
7. The simulator asks the server for the final status of every order.

## When a run passes

All of these must be true:

- every order is `DELIVERED` according to the server;
- no order was accepted successfully more than once;
- no rider had more orders at once than allowed;
- no order that was sent twice became two orders.

Failed requests are counted and shown, but do not fail a run by themselves. Riders send their next position anyway, and the other requests are repeated as a real app would.

## Options

`--help` lists all of them. The most useful:

| Option | Standard | Meaning |
|---|---|---|
| `--riders`, `--orders`, `--seconds` | 100, 300, 120 | Size of the run |
| `--capacity` | 2 | Orders one rider may carry at once |
| `--decline`, `--ignore` | 0.10, 0.05 | Share of offers declined, or left to run out |
| `--speed` | 120 | Metres per second. Unrealistic on purpose, so that a trip fits into the run |
| `--patience` | 120 | Seconds to wait for the last deliveries |
| `--near` | random | Centre as `lat,lng` |
| `--seed` | 1 | Same seed, same places and same choices per rider. Timing still differs a little |
| `--report`, `--label` | | Where to write the page, and what to call the run |

Examples:

```bash
# Few riders for many orders, so that riders are full most of the time
... simulate.py http://localhost:8080 --riders 10 --orders 40 --seconds 20 --patience 240

# Many declined and ignored offers
... simulate.py http://localhost:8080 --orders 100 --seconds 40 --decline 0.3 --ignore 0.2 --patience 240
```

## What it does not do

It does not switch riders off, slow the network or restart parts of the server. `DispatchTest` covers two riders competing for one order. Measured results are in [SIMULATION_RESULTS.md](SIMULATION_RESULTS.md).
