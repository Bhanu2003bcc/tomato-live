#!/usr/bin/env python3
"""Plays a busy evening against a running Tomato Live server and draws what happened.

    WEBHOOK_SECRET=... python3 scripts/simulator/simulate.py http://localhost:8080

By default 100 moving riders and 300 orders in 2 minutes. Riders accept, decline or ignore offers at random.
Uses only the public API, so the server needs EVAL_ENABLED=true. Needs Python 3.9 or newer and no packages.
Writes a report to open in a browser. Exits with 1 if an order went to two riders, a rider got too many orders,
or an order was not delivered. See docs/testing/SIMULATOR_GUIDE.md.
"""
import argparse
import hashlib
import hmac
import json
import math
import os
import pathlib
import random
import sys
import threading
import time
import uuid
from collections import Counter, defaultdict
from concurrent.futures import ThreadPoolExecutor

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))
from contract_check import Server  # noqa: E402

METERS_PER_DEGREE = 111_320
HERE = pathlib.Path(__file__).resolve().parent


class Order:
    def __init__(self, number, customer, restaurant, spot):
        self.number, self.customer, self.restaurant, self.spot = number, customer, restaurant, spot
        self.id = self.final = None
        self.times = {}       # what happened, in seconds since the start
        self.accepted_by = []  # every rider who was told "yes, it is yours"


class Simulation:
    def __init__(self, options, secret):
        self.o, self.secret = options, secret
        self.server = Server(options.server)
        self.random = random.Random(options.seed)
        # A random town by default, so that riders of an earlier run are too far away to be offered these orders.
        town = random.SystemRandom()
        self.centre = options.near or (round(town.uniform(-55, 55), 4), round(town.uniform(-170, 170), 4))
        self.lock = threading.Lock()
        self.orders, self.by_id = [], {}
        self.counts, self.failures = Counter(), Counter()
        self.capacity_violations = []
        self.request_ms = defaultdict(list)
        self.stop = threading.Event()

    # ---- Helpers ----

    def now(self):
        return round(time.monotonic() - self.started, 2)

    def call(self, name, expected, method, path, token=None, body=None, headers=None):
        """One request. Anything but the expected status codes is counted as a failure, never hidden."""
        begin = time.monotonic()
        try:
            status, answer = self.server.call(method, "/api/v1" + path, token, body, headers)
        except Exception as e:  # noqa: BLE001 - a broken connection is a result here, not a bug
            status, answer = type(e).__name__, {}
        with self.lock:
            self.request_ms[name].append((time.monotonic() - begin) * 1000)
            if status not in expected:
                self.failures[f"{name}: {status}"] += 1
        return status, answer

    def until(self, name, expected, *request):
        """Repeats after a server or network failure, as a real client would. Every endpoint used here allows it."""
        while True:
            status, answer = self.call(name, expected, *request)
            if status in expected or (isinstance(status, int) and 400 <= status < 500 and status != 429):
                return status, answer
            if self.stop.wait(1):
                return status, answer

    def point(self, x, y):
        """Metres east and north of the centre, as coordinates."""
        lat, lng = self.centre
        return {"lat": round(lat + y / METERS_PER_DEGREE, 6),
                "lng": round(lng + x / METERS_PER_DEGREE / math.cos(math.radians(lat)), 6)}

    def metres(self, place):
        lat, lng = self.centre
        return ((place["lng"] - lng) * METERS_PER_DEGREE * math.cos(math.radians(lat)),
                (place["lat"] - lat) * METERS_PER_DEGREE)

    def anywhere(self):
        return tuple(self.random.uniform(-self.o.area, self.o.area) for _ in "xy")

    # ---- Preparation ----

    def prepare(self):
        o = self.o
        status, actors = self.server.call("POST", "/api/v1/eval/actors", body={
            "riders": o.riders, "restaurants": o.restaurants, "customers": o.customers,
            "near": self.point(0, 0), "rider_capacity": o.capacity})
        if status != 200:
            raise SystemExit(f"No test accounts ({status}). Is EVAL_ENABLED=true on the server?")
        self.riders, self.restaurants, self.customers = actors["riders"], actors["restaurants"], actors["customers"]
        for place in self.restaurants:
            token = self.customers[0]["token"]
            place["at"] = self.metres(self.server.call("GET", f"/api/v1/restaurants/{place['id']}", token)[1]["location"])
            place["menu"] = self.server.call("GET", f"/api/v1/restaurants/{place['id']}/menu", token)[1]["items"]
        for index, rider in enumerate(self.riders):
            rider.update(index=index, at=self.anywhere(), track=[], jobs={}, luck=random.Random(f"{o.seed}-{index}"))
        for number in range(o.orders):
            self.orders.append(Order(number, self.customers[number % o.customers],
                                     self.random.randrange(o.restaurants), self.anywhere()))

    # ---- One order: customer, payment provider and restaurant ----

    def run_order(self, order):
        place = self.restaurants[order.restaurant]
        body = {"restaurant_id": place["id"], "items": [{"menu_item_id": place["menu"][0]["id"], "quantity": 1}],
                "delivery_location": self.point(*order.spot)}
        send = lambda: self.until("place order", (200, 201), "POST", "/orders", order.customer["token"], body,
                                  {"Idempotency-Key": f"sim-{key}"})
        key = uuid.uuid4()
        order.times["sent"] = self.now()
        if order.number % self.o.repeat_every == 0:
            # An impatient customer presses twice. Both answers must name the same order.
            with ThreadPoolExecutor(2) as pool:
                (status, answer), (_, twin) = pool.map(lambda _: send(), range(2))
            self.counts["orders sent twice"] += 1
            if answer.get("id") != twin.get("id"):
                self.counts["duplicate orders"] += 1
        else:
            status, answer = send()
        if status not in (200, 201):
            return
        order.id = answer["id"]
        with self.lock:
            self.by_id[order.id] = order
        order.times["placed"] = self.now()

        event = json.dumps({"id": f"evt_{uuid.uuid4()}", "type": "payment.succeeded",
                            "data": {"order_id": order.id, "amount": answer["total"]}}).encode()
        stamp = int(time.time())
        digest = hmac.new(self.secret.encode(), f"{stamp}.".encode() + event, hashlib.sha256).hexdigest()
        if self.until("payment webhook", (200,), "POST", "/payments/webhook", None, event,
                      {"X-Signature": f"t={stamp},v1={digest}"})[0] != 200:
            return
        order.times["paid"] = self.now()
        if not self.move(order, place["token"], "ACCEPTED"):
            return
        self.stop.wait(self.random.uniform(*self.o.cooking))
        order.times["ready_sent"] = self.now()  # a rider may see the offer before this answer is back
        if self.move(order, place["token"], "READY"):
            order.times["ready"] = self.now()

    def move(self, order, token, status):
        # 409 means that an earlier try did arrive and only its answer was lost; the last check would show otherwise.
        return self.until("change status", (200,), "POST", f"/orders/{order.id}/status", token,
                          {"status": status})[0] in (200, 409)

    # ---- One rider ----

    def run_rider(self, rider):
        token, me = rider["token"], f"/riders/{rider['id']}"
        seen, last_ping = set(), -1e9
        self.stop.wait(rider["luck"].random() * self.o.poll)
        while not self.stop.is_set():
            begin = time.monotonic()
            self.drive(rider)
            if begin - last_ping >= self.o.ping:
                last_ping = begin
                self.call("rider position", (200,), "POST", me + "/location", token, self.point(*rider["at"]))
                rider["track"].append((self.now(), round(rider["at"][0]), round(rider["at"][1])))
            status, answer = self.call("ask for offers", (200,), "GET", me + "/offers", token)
            for offer in answer.get("offers", []) if status == 200 else []:
                if offer["offer_id"] not in seen and offer["order_id"] in self.by_id:
                    seen.add(offer["offer_id"])
                    self.decide(rider, me, offer)
            self.stop.wait(max(0.0, self.o.poll - (time.monotonic() - begin)))

    def decide(self, rider, me, offer):
        order = self.by_id[offer["order_id"]]
        with self.lock:
            order.times.setdefault("offered", self.now())
            self.counts["offers"] += 1
        chance, path = rider["luck"].random(), f"{me}/offers/{offer['offer_id']}"
        if chance < self.o.ignore:
            self.counts["ignored"] += 1
            return
        if chance < self.o.ignore + self.o.decline:
            self.counts["declined"] += 1
            self.call("decline", (200,), "POST", path + "/reject", rider["token"])
            return
        with ThreadPoolExecutor(2) as pool:  # A double tap: only one of the two may win.
            taps = 2 if order.number % self.o.repeat_every == 0 else 1
            answers = list(pool.map(lambda _: self.call(
                "accept", (200, 409), "POST", path + "/accept", rider["token"])[0], range(taps)))
        won = answers.count(200)
        with self.lock:
            order.accepted_by += [rider["index"]] * won
            if not won:
                self.counts["accepted too late"] += 1
                return
            order.times.setdefault("assigned", self.now())
            rider["jobs"][order.number] = {"order": order, "stage": "to restaurant"}
            if len(rider["jobs"]) > self.o.capacity:
                self.capacity_violations.append((rider["index"], order.number))

    def drive(self, rider):
        """Moves towards the next stop and does what there is to do there."""
        now = time.monotonic()
        step = self.o.speed * (now - rider.get("moved", now))
        rider["moved"] = now
        job = next(iter(rider["jobs"].values()), None)
        if not job:
            return
        order = job["order"]
        goal = self.restaurants[order.restaurant]["at"] if job["stage"] == "to restaurant" else order.spot
        (x, y), gap = rider["at"], math.dist(rider["at"], goal)
        if gap > step:
            rider["at"] = (x + (goal[0] - x) * step / gap, y + (goal[1] - y) * step / gap)
            return
        rider["at"] = goal
        if job["stage"] == "to restaurant":
            if self.move(order, rider["token"], "PICKED_UP"):
                order.times["picked_up"], job["stage"] = self.now(), "to customer"
        elif self.move(order, rider["token"], "DELIVERED"):
            order.times["delivered"] = self.now()
            with self.lock:
                del rider["jobs"][order.number]

    # ---- The whole run ----

    def run(self):
        self.prepare()
        o = self.o
        print(f"{o.riders} riders, {o.orders} orders in {o.seconds} s, {o.restaurants} restaurants, seed {o.seed}", flush=True)
        self.started = time.monotonic()
        riders = [threading.Thread(target=self.run_rider, args=(rider,), daemon=True) for rider in self.riders]
        for thread in riders:
            thread.start()
        time.sleep(o.warm_up)  # Everybody has sent a position by now.
        self.started = time.monotonic()
        for rider in self.riders:
            rider["track"] = [(0, round(rider["at"][0]), round(rider["at"][1]))]
        kitchens = ThreadPoolExecutor(o.orders)
        next_note = 10
        for order in self.orders:
            time.sleep(max(0.0, order.number * o.seconds / o.orders - self.now()))
            kitchens.submit(self.run_order, order)
            next_note = self.note(next_note)
        while self.now() < o.seconds + o.patience and any("delivered" not in x.times for x in self.orders):
            time.sleep(0.25)
            next_note = self.note(next_note)
        self.took = self.now()
        self.stop.set()
        for thread in riders:
            thread.join(timeout=65)
        kitchens.shutdown(wait=True, cancel_futures=True)
        self.ask_for_the_truth()

    def note(self, due):
        if self.now() < due:
            return due
        done = Counter(step for order in self.orders for step in order.times)
        print(f"  {due:>3} s   placed {done['placed']:>3}   with a rider {done['assigned']:>3}   "
              f"delivered {done['delivered']:>3}", flush=True)
        return due + 10

    def ask_for_the_truth(self):
        """The server's own final answer for every order, not only what the simulated people believe."""
        def ask(order):
            if order.id:
                order.final = self.server.call("GET", f"/api/v1/orders/{order.id}", order.customer["token"])[1].get("status")
        with ThreadPoolExecutor(8) as pool:
            list(pool.map(ask, self.orders))

    def results(self):
        gap = lambda start, end: sorted(x.times[end] - x.times[start] for x in self.orders if start in x.times and end in x.times)
        steps = Counter(step for order in self.orders for step in order.times)
        return {
            "settings": {k: getattr(self.o, k) for k in ("riders", "orders", "seconds", "restaurants", "customers", "capacity",
                                                         "ping", "poll", "decline", "ignore", "speed", "area", "seed", "label")},
            "date": time.strftime("%Y-%m-%d"), "took": self.took,
            "orders_placed": steps["placed"], "orders_paid": steps["paid"], "orders_offered": steps["offered"],
            "orders_assigned": steps["assigned"], "orders_delivered": sum(x.final == "DELIVERED" for x in self.orders),
            "double_assignments": sum(len(x.accepted_by) > 1 for x in self.orders),
            "capacity_violations": len(self.capacity_violations),
            "duplicate_orders": self.counts["duplicate orders"], "orders_sent_twice": self.counts["orders sent twice"],
            "offers": self.counts["offers"], "declined": self.counts["declined"], "ignored": self.counts["ignored"],
            "accepted_too_late": self.counts["accepted too late"],
            "failures": dict(self.failures), "requests": sum(map(len, self.request_ms.values())),
            "ready_to_offer_s": spread([max(0.0, x) for x in gap("ready_sent", "offered")]),
            "ready_to_rider_s": spread([max(0.0, x) for x in gap("ready_sent", "assigned")]),
            "request_ms": {name: spread(sorted(values)) for name, values in sorted(self.request_ms.items())},
        }

    def write(self, results, path):
        data = {"results": results,
                "restaurants": [[round(v) for v in place["at"]] for place in self.restaurants],
                "riders": [rider["track"] for rider in self.riders],
                "orders": [{"r": x.restaurant, "at": [round(v) for v in x.spot], "by": x.accepted_by, "t": x.times}
                           for x in self.orders]}
        text = json.dumps(data, separators=(",", ":")).replace("</", "<\\/")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text((HERE / "report.html").read_text().replace("/*DATA*/null", text))


def spread(values):
    """Average, middle and slowest twentieth of sorted values."""
    if not values:
        return None
    at = lambda share: round(values[min(len(values) - 1, math.ceil(share * len(values)) - 1)], 2)
    return {"average": round(sum(values) / len(values), 2), "p50": at(0.5), "p95": at(0.95), "max": round(values[-1], 2)}


def settings():
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0], formatter_class=argparse.ArgumentDefaultsHelpFormatter)
    pair = lambda text: tuple(float(x) for x in text.split(","))
    p.add_argument("server", help="address of the server, such as http://localhost:8080")
    p.add_argument("--riders", type=int, default=100)
    p.add_argument("--orders", type=int, default=300)
    p.add_argument("--seconds", type=float, default=120, help="time in which the orders arrive")
    p.add_argument("--restaurants", type=int, default=5)
    p.add_argument("--customers", type=int, default=200)
    p.add_argument("--capacity", type=int, default=2, help="orders one rider may carry at once")
    p.add_argument("--ping", type=float, default=5, help="seconds between two positions of a rider")
    p.add_argument("--poll", type=float, default=1, help="seconds between two looks for offers")
    p.add_argument("--decline", type=float, default=0.10, help="share of offers declined")
    p.add_argument("--ignore", type=float, default=0.05, help="share of offers left to run out after 30 s")
    p.add_argument("--cooking", type=pair, default=(2, 6), help="shortest,longest cooking time in seconds")
    p.add_argument("--speed", type=float, default=120, help="metres per second; far above real, to fit a trip into the run")
    p.add_argument("--area", type=float, default=1500, help="metres from the centre to the edge")
    p.add_argument("--near", type=pair, help="lat,lng of the centre; a random town if left out")
    p.add_argument("--repeat-every", type=int, default=10, help="every n-th order is sent and accepted twice at once")
    p.add_argument("--warm-up", type=float, default=6, help="seconds for riders to come online first")
    p.add_argument("--patience", type=float, default=120, help="seconds to wait for the last deliveries")
    p.add_argument("--seed", type=int, default=1, help="same seed, same choices")
    p.add_argument("--label", default="", help="what is tested, shown in the report")
    p.add_argument("--report", type=pathlib.Path, default=pathlib.Path("simulation-report.html"))
    return p.parse_args()


def main():
    options = settings()
    simulation = Simulation(options, os.environ.get("WEBHOOK_SECRET") or sys.exit("Set WEBHOOK_SECRET"))
    simulation.run()
    results = simulation.results()
    simulation.write(results, options.report)
    print(json.dumps({k: v for k, v in results.items() if k != "settings"}, indent=2))
    print(f"Report: {options.report.resolve()}")
    passed = (results["orders_delivered"] == options.orders and not results["double_assignments"]
              and not results["capacity_violations"] and not results["duplicate_orders"])
    print("PASSED" if passed else "FAILED")
    sys.exit(0 if passed else 1)


if __name__ == "__main__":
    main()
