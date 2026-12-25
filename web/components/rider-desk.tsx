"use client";

import { useEffect, useMemo, useState } from "react";
import useSWR from "swr";
import { api, messageOf, useAction } from "@/lib/api";
import { distance } from "@/lib/format";
import { useShift } from "@/lib/shift";
import { useStored } from "@/lib/stored";
import { useWaitingCount } from "@/lib/title";
import type { Order, OrderPage, OrderStatus, Place, Restaurant } from "@/lib/types";
import { type Pin, PlacesMap } from "./map";
import { ErrorNotice } from "./notice";
import { dishes } from "./order-summary";
import { PlacePicker } from "./place-picker";
import { useSession } from "./session";
import { Empty, Loading } from "./states";
import { StatusStrip } from "./status-strip";

const OFFERS_MS = 4_000;
const DELIVERIES_MS = 15_000;

type OpenOffer = { offer_id: string; order_id: string };
type Offer = OpenOffer & {
  restaurant: Restaurant;
  delivery_location: Place;
  pickup_distance_meters: number;
  item_count: number;
  seconds_left: number;
};
type Attempt = (path: string, options: Parameters<typeof api>[1]) => Promise<void>;

export function RiderDesk() {
  const { id } = useSession();
  const [online, setOnline] = useStored("tomato.online", false);
  const [byHand, setByHand] = useStored<Place | null>("tomato.rider-place", null);
  const [choosing, setChoosing] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  const deliveries = useSWR<OrderPage>("orders?status=READY,PICKED_UP&limit=20", { refreshInterval: DELIVERIES_MS });
  const offers = useSWR<{ offers: OpenOffer[] }>(online ? `riders/${id}/offers` : null, {
    refreshInterval: OFFERS_MS,
    refreshWhenHidden: true,
  });
  const under = deliveries.data?.orders ?? [];
  const open = online ? (offers.data?.offers ?? []) : [];
  const shift = useShift(id, { online, byHand, busy: under.length > 0 });
  useWaitingCount(open.length, "Deliveries");

  // The reason is kept here, because an offer that came too late disappears with its card.
  const attempt: Attempt = async (path, options) => {
    setProblem(null);
    try {
      await api(path, options);
    } catch (reason) {
      setProblem(messageOf(reason));
    }
    await Promise.all([offers.mutate(), deliveries.mutate()]);
  };

  return (
    <div className="grid gap-5">
      <h1>Deliveries</h1>
      <section aria-label="Shift" className="card grid gap-3">
        <div className="flex items-center justify-between gap-4">
          <div>
            <p id="online" className="text-lg font-semibold">Take deliveries</p>
            <p className="text-muted">
              {online ? "You are online. Keep this page open, so your position reaches us." : "You are offline and get no new offers."}
            </p>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={online}
            aria-labelledby="online"
            onClick={() => setOnline(!online)}
            className="group h-11 w-18 shrink-0 rounded-full border border-edge bg-canvas p-1 transition-colors aria-checked:border-leaf aria-checked:bg-leaf"
          >
            <span className="block size-8 rounded-full bg-edge transition-transform group-aria-checked:translate-x-7 group-aria-checked:bg-white" />
          </button>
        </div>
        <ErrorNotice>{shift.problem}</ErrorNotice>
        <label className="flex min-h-11 cursor-pointer items-center gap-3 border-t border-line pt-2">
          <input
            type="checkbox"
            className="size-5 shrink-0 accent-tomato"
            checked={choosing || byHand !== null}
            onChange={(event) => {
              setChoosing(event.target.checked);
              if (!event.target.checked) setByHand(null);
            }}
          />
          <span>Set my position on the map <span className="text-muted">instead of using this device’s</span></span>
        </label>
        {(choosing || byHand) && <PlacePicker value={byHand} onChange={setByHand} hint="Move the map until the pin is where you are." />}
      </section>
      <ErrorNotice>{problem}</ErrorNotice>

      {online && (
        <section aria-labelledby="offers" aria-live="polite" className="grid gap-3">
          <h2 id="offers">Offers</h2>
          {open.length === 0 ? (
            <Empty>{offers.error ? messageOf(offers.error) : "New offers appear here. You have 30 seconds to answer each one."}</Empty>
          ) : (
            <ul className="grid gap-3 sm:grid-cols-2">
              {open.map((offer) => <OfferCard key={offer.offer_id} id={offer.offer_id} attempt={attempt} onGone={offers.mutate} />)}
            </ul>
          )}
        </section>
      )}

      <section aria-labelledby="under" className="grid gap-3">
        <h2 id="under">Your deliveries</h2>
        {!deliveries.data ? (
          deliveries.error ? <ErrorNotice>{messageOf(deliveries.error)}</ErrorNotice> : <Loading rows={1} />
        ) : under.length === 0 ? (
          <Empty>Nothing to deliver right now.</Empty>
        ) : (
          under.map((order) => <Delivery key={order.id} order={order} me={shift.place} attempt={attempt} />)
        )}
      </section>
    </div>
  );
}

function OfferCard({ id, attempt, onGone }: { id: string; attempt: Attempt; onGone: () => unknown }) {
  const { id: riderId } = useSession();
  const path = `riders/${riderId}/offers/${id}`;
  const { data: offer } = useSWR<Offer>(path, { revalidateOnFocus: false, revalidateOnReconnect: false });
  const { run, pending } = useAction((answer: "accept" | "reject") => attempt(`${path}/${answer}`, { method: "POST" }));
  if (!offer) return <li className="card"><Loading rows={1} /></li>;

  const { restaurant, delivery_location, pickup_distance_meters, item_count, seconds_left } = offer;
  return (
    <li className="card grid gap-3 border-tomato">
      <div className="flex items-start justify-between gap-3">
        <p className="min-w-0 text-lg font-semibold break-words">{restaurant.name}</p>
        <Countdown from={seconds_left} onEnd={onGone} />
      </div>
      <p className="text-muted">
        {distance(pickup_distance_meters)} to the restaurant, then about {distance(between(restaurant.location, delivery_location))} to the customer.{" "}
        {item_count === 1 ? "1 dish" : `${item_count} dishes`}.
      </p>
      <div className="flex gap-3">
        <button type="button" className="button flex-1" onClick={() => run("accept")} disabled={pending}>Accept</button>
        <button type="button" className="button button-quiet" onClick={() => run("reject")} disabled={pending}>Decline</button>
      </div>
    </li>
  );
}

/** As the crow flies, which is close enough to decide on an offer. */
function between(a: Place, b: Place) {
  const radians = Math.PI / 180;
  const x = (b.lng - a.lng) * radians * Math.cos(((a.lat + b.lat) / 2) * radians);
  const y = (b.lat - a.lat) * radians;
  return Math.hypot(x, y) * 6_371_000;
}

function Countdown({ from, onEnd }: { from: number; onEnd: () => unknown }) {
  const [left, setLeft] = useState(from);
  useEffect(() => {
    if (left <= 0) {
      onEnd();
      return;
    }
    const timer = setTimeout(() => setLeft(left - 1), 1000);
    return () => clearTimeout(timer);
  }, [left, onEnd]);
  return (
    <p role="timer" aria-live="off" className={`number shrink-0 rounded-control px-2 py-1 font-semibold ${left <= 10 ? "bg-tomato text-white" : "bg-tomato-soft text-tomato-deep"}`}>
      {left} s left
    </p>
  );
}

function Delivery({ order, me, attempt }: { order: Order; me: Place | null; attempt: Attempt }) {
  const { restaurant, customer_name, delivery_location, status } = order;
  const { run, pending } = useAction((next: OrderStatus) => attempt(`orders/${order.id}/status`, { body: { status: next } }));
  const collected = status === "PICKED_UP";
  const target = collected ? delivery_location : restaurant.location;
  const pins = useMemo(() => {
    const places: Pin[] = [{ place: restaurant.location, name: restaurant.name }, { place: delivery_location, name: customer_name }];
    if (me) places.push({ place: me, name: "You", rider: true });
    return places;
  }, [restaurant, delivery_location, customer_name, me]);

  return (
    <article className="card grid gap-4">
      <div>
        <h3 className="text-xl font-bold break-words">{collected ? `Bring it to ${customer_name}` : `Pick up at ${restaurant.name}`}</h3>
        <p className="break-words text-muted">{dishes(order)}</p>
      </div>
      <StatusStrip status={status} />
      <PlacesMap pins={pins} label={`Map of the way from ${restaurant.name} to ${customer_name}`} />
      <div className="flex flex-wrap gap-3">
        {collected ? (
          <button type="button" className="button flex-1" onClick={() => run("DELIVERED")} disabled={pending}>Delivered</button>
        ) : (
          <button type="button" className="button flex-1" onClick={() => run("PICKED_UP")} disabled={pending}>I have the food</button>
        )}
        <a href={`https://www.google.com/maps/dir/?api=1&destination=${target.lat},${target.lng}`} target="_blank" rel="noreferrer" className="button button-quiet">
          Open route
        </a>
      </div>
    </article>
  );
}
