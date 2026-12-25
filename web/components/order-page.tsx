"use client";

import Link from "next/link";
import { useMemo } from "react";
import useSWR from "swr";
import { api, ApiError, useAction } from "@/lib/api";
import { duration, money, time } from "@/lib/format";
import { type Tracking, useTracking } from "@/lib/tracking";
import { isFinished, type Order } from "@/lib/types";
import { ConfirmButton } from "./confirm-button";
import { type Pin, PlacesMap } from "./map";
import { ErrorNotice } from "./notice";
import { OrderSummary } from "./order-summary";
import { LoadError, Loading } from "./states";
import { StatusStrip } from "./status-strip";
import { SupportChat } from "./support-chat";

/** Live events tell about changes at once. This catches what they do not cover, such as a payment. */
const RELOAD_MS = 10_000;

const isPaid = (order: Order) => order.payment_status === "SUCCEEDED";

function headline(order: Order) {
  const { name } = order.restaurant;
  switch (order.status) {
    case "PLACED": return isPaid(order) ? `Waiting for ${name} to accept` : `Pay to send your order to ${name}`;
    case "ACCEPTED": return `${name} is cooking`;
    case "READY": return order.rider_name ? `${order.rider_name} is going to the restaurant` : "Your food is ready. We are looking for a rider";
    case "PICKED_UP": return `${order.rider_name ?? "Your rider"} is bringing your food`;
    case "DELIVERED": return "Delivered. Enjoy your meal";
    case "CANCELLED": return "This order was cancelled";
  }
}

export function OrderPage({ id }: { id: string }) {
  const { data: order, error, mutate } = useSWR<Order>(`orders/${id}/details`, {
    refreshInterval: (latest) => (latest && isFinished(latest.status) ? 0 : RELOAD_MS),
  });
  const tracking = useTracking(id, order !== undefined && !isFinished(order.status), () => void mutate());
  if (!order) return error ? <LoadError error={error} retry={mutate} /> : <Loading />;

  const active = !isFinished(order.status);
  return (
    <div className="grid gap-5">
      <Link href="/orders" className="link justify-self-start">All orders</Link>
      <div className="grid items-start gap-5 lg:grid-cols-[1fr_24rem]">
        <div className="grid gap-5">
          <section aria-label="Progress" className="card grid gap-5">
            <div aria-live="polite">
              <h1 className="break-words">{headline(order)}</h1>
              {active && <Arrival tracking={tracking} />}
              {order.payment_status === "REFUNDED" && <p className="mt-1 text-muted">Your payment was returned.</p>}
            </div>
            <StatusStrip status={order.status} />
            {order.status === "PLACED" && !isPaid(order) && <Payment order={order} onPaid={mutate} />}
          </section>
          {active && isPaid(order) && <LiveMap order={order} tracking={tracking} />}
        </div>
        <div className="grid gap-5">
          <OrderSummary order={order} />
          <SupportChat orderId={id} />
          {order.status === "PLACED" && (
            <ConfirmButton
              label="Cancel order"
              question="Cancel this order?"
              yes="Yes, cancel it"
              no="Keep the order"
              onConfirm={async () => {
                await api(`orders/${id}/status`, { body: { status: "CANCELLED" } });
                await mutate();
              }}
            />
          )}
        </div>
      </div>
    </div>
  );
}

function Arrival({ tracking: { eta, location, live } }: { tracking: Tracking }) {
  return (
    <>
      {eta?.eta_seconds != null && (
        <p className="mt-2"><span className="number text-xl font-bold text-tomato">About {duration(eta.eta_seconds)}</span> <span className="text-muted">estimated until it reaches you</span></p>
      )}
      {location?.stale && <p className="mt-1 text-muted">Last seen at {time(location.recorded_at)}. We are waiting for a new position.</p>}
      {!live && <p className="mt-1 text-sm text-muted">Connecting to live updates…</p>}
    </>
  );
}

function LiveMap({ order, tracking: { location } }: { order: Order; tracking: Tracking }) {
  const { restaurant, delivery_location, rider_name } = order;
  const pins = useMemo(() => {
    const places: Pin[] = [{ place: restaurant.location, name: restaurant.name }, { place: delivery_location, name: "You" }];
    if (location) places.push({ place: location, name: rider_name ?? "Rider", rider: true });
    return places;
  }, [restaurant, delivery_location, rider_name, location]);
  return <PlacesMap pins={pins} label="Map of the restaurant, your place and the rider" />;
}

function Payment({ order, onPaid }: { order: Order; onPaid: () => Promise<Order | undefined> }) {
  const { run, pending, error } = useAction(async () => {
    try {
      await api(`payments/mock/${order.id}`, { body: { succeed: true } });
    } catch (reason) {
      throw reason instanceof ApiError && reason.status === 404 ? new Error("Payments are switched off on this server.") : reason;
    }
    // The payment service reports back to the backend on its own, usually within a second.
    for (let attempt = 0; attempt < 10; attempt++) {
      const latest = await onPaid();
      if (latest && latest.payment_status !== order.payment_status) return;
      await new Promise((resolve) => setTimeout(resolve, 500));
    }
  });

  return (
    <div className="grid gap-3 border-t border-line pt-4 sm:justify-items-start">
      {order.payment_status === "FAILED" && <p className="text-tomato-deep">The last payment failed. Please try again.</p>}
      <ErrorNotice>{error}</ErrorNotice>
      <button type="button" className="button number" onClick={() => run()} disabled={pending}>
        {pending ? "Paying…" : `Pay ${money(order.total)}`}
      </button>
      <p className="text-sm text-muted">This is a demo. No real money is taken.</p>
    </div>
  );
}
