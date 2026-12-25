#!/usr/bin/env python3
"""Checks a running Tomato Live server from the outside, the way an evaluator would.

    WEBHOOK_SECRET=... python3 scripts/contract_check.py https://your-app.onrender.com

Uses only the public API and the tokens from POST /api/eval/actors, so the server needs EVAL_ENABLED=true.
Needs Python 3.9 or newer and no packages. Takes about 45 seconds, because one offer is left to expire.
Exits with 1 if any check fails.
"""
import hashlib
import hmac
import http.client
import json
import os
import random
import sys
import threading
import time
import traceback
import urllib.parse
import uuid
from concurrent.futures import ThreadPoolExecutor

ENDPOINTS = [
    ("post", "/api/orders"), ("post", "/api/orders/{id}/status"), ("get", "/api/orders/{id}"),
    ("get", "/api/orders/{id}/track"), ("post", "/api/riders/{id}/location"), ("get", "/api/riders/{id}/offers"),
    ("post", "/api/riders/{id}/offers/{offerId}/accept"), ("post", "/api/payments/webhook"),
    ("post", "/api/support/ask"), ("post", "/api/eval/actors"),
]


class Results:
    def __init__(self):
        self.lock = threading.Lock()
        self.passed = self.failed = 0

    def check(self, name, ok, seen=None):
        """Records one check. What was seen is printed only when it fails."""
        with self.lock:
            if ok:
                self.passed += 1
                print(f"PASS  {name}", flush=True)
            else:
                self.failed += 1
                print(f"FAIL  {name}   got: {str(seen)[:300]}", flush=True)
        return ok


class Server:
    def __init__(self, address):
        url = urllib.parse.urlsplit(address)
        self.scheme, self.host = url.scheme, url.netloc
        self.kept = threading.local()

    def connect(self, timeout):
        kind = http.client.HTTPSConnection if self.scheme == "https" else http.client.HTTPConnection
        return kind(self.host, timeout=timeout)

    def call(self, method, path, token=None, body=None, headers=None):
        """Returns the status code and the parsed JSON, or the text if it is not JSON."""
        data = body if body is None or isinstance(body, bytes) else json.dumps(body).encode()
        send = {"Content-Type": "application/json", **(headers or {})}
        if token:
            send["Authorization"] = "Bearer " + token
        while True:
            reused = getattr(self.kept, "connection", None)
            connection = reused or self.connect(timeout=60)
            self.kept.connection = None
            try:
                connection.request(method, path, data, send)
                response = connection.getresponse()
                text = response.read().decode()
            except (http.client.RemoteDisconnected, ConnectionError):
                connection.close()
                if reused:
                    continue  # The server closed an idle connection. Try once more with a new one.
                raise
            self.kept.connection = connection
            if response.status in (301, 302, 303, 307, 308):
                return self.call("GET", response.headers["Location"])
            try:
                return response.status, json.loads(text)
            except ValueError:
                return response.status, text


class Tracking(threading.Thread):
    """Reads one order's live event stream in the background."""

    def __init__(self, server, order_id, token):
        super().__init__(daemon=True)
        self.events, self.ended = [], False
        self.connection = server.connect(timeout=60)
        headers = {"Accept": "text/event-stream", **({"Authorization": "Bearer " + token} if token else {})}
        self.connection.request("GET", f"/api/orders/{order_id}/track", headers=headers)
        self.response = self.connection.getresponse()
        self.status = self.response.status
        self.type = self.response.headers.get("Content-Type", "")
        if self.status == 200:
            self.start()

    def run(self):
        name = None
        try:
            for raw in self.response:
                line = raw.decode().rstrip("\r\n")
                if line.startswith("event:"):
                    name = line[6:].strip()
                elif line.startswith("data:"):
                    self.events.append((name, json.loads(line[5:]), time.time()))
        except OSError:
            pass
        self.ended = True

    def wait(self, name, matches=lambda data: True, seconds=20):
        return eventually(lambda: next((e for e in self.events if e[0] == name and matches(e[1])), None), seconds)


def eventually(condition, seconds, pause=0.1):
    """Repeats until the condition gives a value. Returns it, or None when the time is up."""
    end = time.time() + seconds
    while True:
        value = condition()
        if value or time.time() > end:
            return value or None
        time.sleep(pause)


def at_once(calls):
    """Starts all calls together and returns their results in order."""
    start = threading.Barrier(len(calls))

    def run(call):
        start.wait()
        return call()
    with ThreadPoolExecutor(len(calls)) as pool:
        return list(pool.map(run, calls))


class ContractCheck:
    def __init__(self, server, secret):
        self.server, self.secret = server, secret
        # A random town, so that riders still online from another run are too far away to be offered these orders.
        self.near = {"lat": round(random.uniform(-60, 60), 4), "lng": round(random.uniform(-179, 179), 4)}
        self.results = Results()
        self.check = self.results.check
        self.done = threading.Event()
        self.moved = {}

    def place(self, north):
        """A point the given number of degrees north of the restaurants. 0.001 is about 111 m."""
        return {"lat": round(self.near["lat"] + north, 4), "lng": self.near["lng"]}

    # ---- Steps shared by both orders ----

    def pay(self, order, amount=None, event=None, secret=None, age=0, tamper=False, signed=True):
        body = json.dumps({"id": event or f"evt_{uuid.uuid4()}", "type": "payment.succeeded",
                           "data": {"order_id": order["id"], "amount": amount or order["total"]}}).encode()
        stamp = int(time.time()) - age
        digest = hmac.new((secret or self.secret).encode(), f"{stamp}.".encode() + body, hashlib.sha256).hexdigest()
        if tamper:
            body = body.replace(b"payment.succeeded", b"payment.succeeded ")
        headers = {"X-Signature": f"t={stamp},v1={digest}"} if signed else {}
        return self.server.call("POST", "/api/payments/webhook", body=body, headers=headers)

    def move(self, order, actor, status):
        return self.server.call("POST", f"/api/orders/{order['id']}/status", actor["token"], {"status": status})

    def offers(self, rider):
        return self.server.call("GET", f"/api/riders/{rider['id']}/offers", rider["token"])

    def riders_offered(self, order):
        """The riders who hold an open offer for this order right now, each with the offer."""
        with ThreadPoolExecutor(len(self.riders)) as pool:
            answers = pool.map(lambda rider: (rider, self.offers(rider)[1]), self.riders)
            return [(rider, offer) for rider, answer in answers for offer in answer["offers"]
                    if offer["order_id"] == order["id"]]

    def answer(self, rider, offer, verb="accept"):
        return self.server.call("POST", f"/api/riders/{rider['id']}/offers/{offer['offer_id']}/{verb}", rider["token"])

    def ping(self, rider, place=None, as_rider=None):
        return self.server.call("POST", f"/api/riders/{rider['id']}/location", (as_rider or rider)["token"],
                                place or self.near)

    def ask(self, order, customer, question):
        return self.server.call("POST", "/api/support/ask", customer["token"],
                                {"order_id": order["id"], "question": question})

    def order_body(self, restaurant, customer):
        items = self.server.call("GET", f"/api/restaurants/{restaurant['id']}/menu", customer["token"])[1]["items"]
        body = {"restaurant_id": restaurant["id"], "items": [{"menu_item_id": items[0]["id"], "quantity": 2}],
                "delivery_location": self.place(0.006)}
        return body, round(items[0]["price"] * 2, 2)

    # ---- The checks ----

    def health_and_docs(self):
        status, health = self.server.call("GET", "/actuator/health")
        self.check("health: up, with database, Redis and RabbitMQ connected",
                   status == 200 and health["status"] == "UP", health)
        status, page = self.server.call("GET", "/docs")
        self.check("GET /docs: opens the API documentation", status == 200 and "swagger" in str(page).lower(), status)
        status, spec = self.server.call("GET", "/v3/api-docs")
        missing = [f"{m} {p}" for m, p in ENDPOINTS if m not in spec.get("paths", {}).get(p, {})]
        self.check("GET /docs: lists all ten required endpoints", status == 200 and not missing, missing)
        self.check("GET /docs: gives this server's address, with the right scheme",
                   spec["servers"][0]["url"].startswith(self.server.scheme + "://"), spec["servers"])

    def actors(self):
        asked = {"riders": 10, "restaurants": 5, "customers": 20, "near": self.near, "rider_capacity": 2}
        status, actors = self.server.call("POST", "/api/eval/actors", body=asked)
        if not self.check("POST /api/eval/actors: 200", status == 200, (status, actors)):
            raise SystemExit("Cannot continue without actors. Is EVAL_ENABLED=true on the server?")
        self.check("POST /api/eval/actors: exactly the agreed fields",
                   set(actors) == {"riders", "restaurants", "customers"}
                   and all(set(r) == {"id", "token", "capacity"} and r["capacity"] == 2 for r in actors["riders"])
                   and all(set(a) == {"id", "token"} for a in actors["restaurants"] + actors["customers"]),
                   {kind: list(people[0]) for kind, people in actors.items()})
        counts = {kind: len(people) for kind, people in actors.items()}
        self.check("POST /api/eval/actors: as many of each as asked for",
                   counts == {kind: asked[kind] for kind in counts}, counts)
        self.riders, self.restaurants, self.customers = actors["riders"], actors["restaurants"], actors["customers"]

    def ordering(self, restaurant, customer, stranger):
        body, price = self.order_body(restaurant, customer)
        key = {"Idempotency-Key": str(uuid.uuid4())}
        status, error = self.server.call("POST", "/api/orders", body=body)
        self.check("POST /api/orders: 401 without a token, in the standard error format",
                   status == 401 and {"code", "message"} <= set(error["error"]) and error["correlation_id"], error)
        copies = at_once([lambda: self.server.call("POST", "/api/orders", customer["token"], body, key)] * 8)
        order = copies[0][1]
        self.check("POST /api/orders: 201 with id, status and total",
                   any(s == 201 for s, _ in copies) and order["id"] and order["status"] == "PLACED"
                   and order["total"] == price, copies[0])
        self.check("POST /api/orders: 8 simultaneous requests with one Idempotency-Key make one order",
                   sorted(s for s, _ in copies) == [200] * 7 + [201] and len({o["id"] for _, o in copies}) == 1,
                   [s for s, _ in copies])
        changed = {**body, "items": [{**body["items"][0], "quantity": 3}]}
        status, _ = self.server.call("POST", "/api/orders", customer["token"], changed, key)
        self.check("POST /api/orders: 422 for the same key with a different order", status == 422, status)
        status, _ = self.server.call("POST", "/api/orders", customer["token"], {**body, "items": []})
        self.check("POST /api/orders: 400 for an invalid order", status == 400, status)
        status, _ = self.server.call("POST", "/api/orders", self.riders[0]["token"], body)
        self.check("POST /api/orders: 403 for a rider", status == 403, status)

        path = f"/api/orders/{order['id']}"
        seen = [self.server.call("GET", path, who["token"]) for who in (customer, restaurant, stranger)]
        self.check("GET /api/orders/{id}: shown to its customer and restaurant, 403 for another customer",
                   [s for s, _ in seen] == [200, 200, 403] and seen[0][1]["id"] == order["id"], seen)
        status, _ = self.server.call("GET", f"/api/orders/{uuid.uuid4()}", customer["token"])
        self.check("GET /api/orders/{id}: 404 for an unknown order", status == 404, status)
        return order

    def payment(self, order, restaurant, customer):
        self.check("POST /api/orders/{id}/status: 409 when accepting an unpaid order",
                   self.move(order, restaurant, "ACCEPTED")[0] == 409)
        self.check("POST /api/orders/{id}/status: 409 for a step that skips others",
                   self.move(order, restaurant, "READY")[0] == 409)
        self.check("POST /api/orders/{id}/status: 403 when the customer tries to accept",
                   self.move(order, customer, "ACCEPTED")[0] == 403)
        refused = [self.pay(order, signed=False), self.pay(order, secret="wrong"), self.pay(order, tamper=True),
                   self.pay(order, age=3600)]
        self.check("POST /api/payments/webhook: 401 if unsigned, forged, altered or an hour old",
                   [s for s, _ in refused] == [401] * 4, refused)
        self.check("POST /api/payments/webhook: 422 for a wrong amount",
                   self.pay(order, amount=order["total"] + 1)[0] == 422)
        self.check("POST /api/orders/{id}/status: still 409 after all refused payments",
                   self.move(order, restaurant, "ACCEPTED")[0] == 409)
        event = f"evt_{uuid.uuid4()}"
        answers = at_once([lambda: self.pay(order, event=event)] * 5)
        self.check("POST /api/payments/webhook: 200 for 5 copies of one event, processed once",
                   [s for s, _ in answers] == [200] * 5
                   and [a["result"] for _, a in answers].count("PROCESSED") == 1, answers)

    def full_order(self):
        """One order from placing to delivery, with every endpoint on the way."""
        restaurant, customer, stranger = self.restaurants[0], self.customers[0], self.customers[1]
        order = self.ordering(restaurant, customer, stranger)

        live = Tracking(self.server, order["id"], customer["token"])
        first = live.wait("snapshot")
        self.check("GET /api/orders/{id}/track: opens an event stream that starts with a snapshot",
                   live.status == 200 and live.type.startswith("text/event-stream") and first
                   and live.events[0][0] == "snapshot" and first[1]["status"] == "PLACED", (live.status, first))
        self.check("GET /api/orders/{id}/track: 401 without a token, 403 for another customer",
                   (Tracking(self.server, order["id"], None).status,
                    Tracking(self.server, order["id"], stranger["token"]).status) == (401, 403))

        self.payment(order, restaurant, customer)
        status, accepted = self.move(order, restaurant, "ACCEPTED")
        self.check("POST /api/orders/{id}/status: ACCEPTED once paid",
                   status == 200 and accepted["status"] == "ACCEPTED", accepted)
        status, _ = self.move(order, restaurant, "READY")
        ready = time.time()
        self.check("POST /api/orders/{id}/status: READY", status == 200, status)

        offered = eventually(lambda: self.riders_offered(order), 15)
        waited = time.time() - ready
        self.check("GET /api/riders/{id}/offers: one rider is offered the order, with offer_id and order_id",
                   offered and len(offered) == 1 and set(offered[0][1]) == {"offer_id", "order_id"}, offered)
        rider, offer = offered[0]
        other = next(r for r in self.riders if r["id"] != rider["id"])
        self.check("GET /api/riders/{id}/offers: 403 for another rider",
                   self.server.call("GET", f"/api/riders/{rider['id']}/offers", other["token"])[0] == 403)
        self.check("POST .../offers/{offerId}/accept: refused for a rider who was not asked",
                   self.answer(other, offer)[0] in (403, 404))
        answers = sorted(s for s, _ in at_once([lambda: self.answer(rider, offer)] * 5))
        self.check("POST .../offers/{offerId}/accept: 5 simultaneous accepts, one succeeds",
                   answers == [200, 409, 409, 409, 409], answers)
        self.check("GET /api/riders/{id}/offers: an empty list once answered",
                   eventually(lambda: not self.riders_offered(order), 3))

        place = self.place(0.003)
        self.moved[rider["id"]] = place
        sent = time.time()
        status, _ = self.ping(rider, place)
        moved = live.wait("location", lambda data: abs(data["lat"] - place["lat"]) < 0.0001)
        eta = live.wait("eta", lambda data: data["eta_seconds"])
        self.check("POST /api/riders/{id}/location: 200, and the customer sees the new place and an ETA",
                   status == 200 and moved and eta, (status, moved, eta))
        self.check("POST /api/riders/{id}/location: 403 for another rider, 400 for an impossible place",
                   (self.ping(rider, as_rider=other)[0], self.ping(rider, {"lat": 95, "lng": 0})[0]) == (403, 400))

        status, reply = self.ask(order, customer, "Where is my order?")
        self.check("POST /api/support/ask: answers with the real status",
                   status == 200 and reply["status"] == "READY" and "rider" in reply["answer"].lower(), reply)
        status, reply = self.ask(order, customer, "Why is it late?")
        self.check("POST /api/support/ask: does not invent a delay",
                   status == 200 and ("No delay is recorded" in reply["answer"] or reply["answered_by"] == "AI"), reply)
        self.check("POST /api/support/ask: 403 for another customer",
                   self.ask(order, stranger, "Where is my order?")[0] == 403)

        self.check("POST /api/orders/{id}/status: 403 when another rider tries to pick up",
                   self.move(order, other, "PICKED_UP")[0] == 403)
        steps = [self.move(order, rider, "PICKED_UP")[0], self.move(order, rider, "DELIVERED")[0]]
        self.check("POST /api/orders/{id}/status: PICKED_UP and DELIVERED by the assigned rider",
                   steps == [200, 200], steps)
        self.check("POST /api/orders/{id}/status: 409 after delivery",
                   self.move(order, rider, "DELIVERED")[0] == 409)
        ended = eventually(lambda: live.ended, 20)
        seen = [data["status"] for name, data, _ in live.events if name == "status"]
        self.check("GET /api/orders/{id}/track: ends after delivery, having ended on DELIVERED",
                   ended and seen and seen[-1] == "DELIVERED", (ended, seen))
        status, final = self.server.call("GET", f"/api/orders/{order['id']}", customer["token"])
        self.check("GET /api/orders/{id}: DELIVERED", status == 200 and final["status"] == "DELIVERED", final)
        self.timings = (f"first offer {waited:.1f} s after READY; rider's new place reached the customer "
                        f"{moved[2] - sent:.2f} s after it was sent") if moved else ""

    def ignored_offer(self):
        """A rider who does not answer loses the offer after 30 seconds and someone else is asked."""
        restaurant, customer = self.restaurants[1], self.customers[2]
        body, _ = self.order_body(restaurant, customer)
        order = self.server.call("POST", "/api/orders", customer["token"], body)[1]
        self.pay(order)
        self.move(order, restaurant, "ACCEPTED")
        self.move(order, restaurant, "READY")
        first = eventually(lambda: self.riders_offered(order), 15)
        since = time.time()
        rider, offer = first[0]
        second = eventually(lambda: [o for o in self.riders_offered(order) if o[0]["id"] != rider["id"]], 45, 0.5)
        waited = time.time() - since
        self.check("offers: an ignored one goes to another rider after 30 seconds",
                   second and 28 <= waited <= 40, f"{waited:.0f} s, {second}")
        self.check("POST .../offers/{offerId}/accept: 409 once expired", self.answer(rider, offer)[0] == 409)
        next_rider, next_offer = second[0]
        steps = [self.answer(next_rider, next_offer)[0], self.move(order, next_rider, "PICKED_UP")[0],
                 self.move(order, next_rider, "DELIVERED")[0]]
        self.check("offers: the next rider accepts and delivers", steps == [200] * 3, steps)

    def keep_riders_online(self):
        while not self.done.wait(5):
            for rider in self.riders:
                self.ping(rider, self.moved.get(rider["id"]))

    def run(self):
        started = time.time()
        self.timings = ""
        self.health_and_docs()
        self.actors()
        threading.Thread(target=self.keep_riders_online, daemon=True).start()
        with ThreadPoolExecutor(2) as pool:
            for job in [pool.submit(self.full_order), pool.submit(self.ignored_offer)]:
                try:
                    job.result()
                except Exception:
                    self.check("the flow runs to its end", False, traceback.format_exc()[-280:])
        self.done.set()
        print(f"\n{self.results.passed} passed, {self.results.failed} failed in {time.time() - started:.0f} s. "
              + self.timings)
        return self.results.failed == 0


if __name__ == "__main__":
    if len(sys.argv) != 2 or not os.environ.get("WEBHOOK_SECRET"):
        sys.exit(__doc__)
    sys.exit(0 if ContractCheck(Server(sys.argv[1].rstrip("/")), os.environ["WEBHOOK_SECRET"]).run() else 1)
