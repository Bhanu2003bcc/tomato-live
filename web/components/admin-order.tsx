"use client";

import Link from "next/link";
import useSWR from "swr";
import { api } from "@/lib/api";
import { dayAndTime, duration, time } from "@/lib/format";
import { useTracking } from "@/lib/tracking";
import { isFinished, type Order, type PaymentStatus } from "@/lib/types";
import { ConfirmButton } from "./confirm-button";
import { LiveMap } from "./live-map";
import { OrderSummary } from "./order-summary";
import { LoadError, Loading } from "./states";
import { STATUS_NAMES, StatusStrip } from "./status-strip";

const RELOAD_MS = 10_000;
const PAYMENT_NAMES: Record<PaymentStatus, string> = {
  PENDING: "Not paid yet", SUCCEEDED: "Paid", FAILED: "Failed", REFUNDED: "Returned",
};

export function AdminOrder({ id }: { id: string }) {
  const { data: order, error, mutate } = useSWR<Order>(`orders/${id}/details`, {
    refreshInterval: (latest) => (latest && isFinished(latest.status) ? 0 : RELOAD_MS),
  });
  const active = order !== undefined && !isFinished(order.status);
  const tracking = useTracking(id, active, () => void mutate());
  if (!order) return error ? <LoadError error={error} retry={mutate} /> : <Loading />;

  const people = [
    ["Restaurant", order.restaurant.name],
    ["Customer", order.customer_name],
    ["Rider", order.rider_name ?? "None yet"],
    ["Payment", PAYMENT_NAMES[order.payment_status]],
    ["Placed", dayAndTime(order.created_at)],
  ];
  return (
    <div className="grid gap-5">
      <div>
        <Link href="/admin/orders" className="link">All orders</Link>
        <h1 className="mt-2 break-words">Order from {order.restaurant.name}</h1>
        <p className="mt-1 text-sm break-all text-muted">{order.id}</p>
      </div>
      <div className="grid items-start gap-5 lg:grid-cols-[1fr_24rem]">
        <div className="grid gap-5">
          <section aria-label="Progress" className="card grid gap-4">
            <StatusStrip status={order.status} />
            {tracking.eta?.eta_seconds != null && <p className="text-muted">Estimated arrival in {duration(tracking.eta.eta_seconds)}</p>}
          </section>
          {active && <LiveMap order={order} tracking={tracking} home={order.customer_name} />}
          <section className="card">
            <h2 id="history" className="mb-3">History</h2>
            <ol aria-labelledby="history" className="grid gap-2">
              {order.history.map((step, index) => (
                <li key={step.status} className="flex flex-wrap gap-x-4">
                  <span className="w-24 font-semibold">{STATUS_NAMES[step.status]}</span>
                  <span className="number">{time(step.changed_at)}</span>
                  {index > 0 && <span className="text-muted">after {duration(secondsBetween(order.history[index - 1]!.changed_at, step.changed_at))}</span>}
                </li>
              ))}
            </ol>
          </section>
        </div>
        <div className="grid gap-5">
          <section aria-label="People and payment" className="card">
            <dl className="grid gap-2">
              {people.map(([name, value]) => (
                <div key={name} className="flex justify-between gap-4">
                  <dt className="text-muted">{name}</dt>
                  <dd className="min-w-0 text-right font-medium break-words">{value}</dd>
                </div>
              ))}
            </dl>
          </section>
          <OrderSummary order={order} title="Dishes" />
          {["PLACED", "ACCEPTED", "READY"].includes(order.status) && (
            <ConfirmButton
              label="Cancel order"
              question="Cancel this order for everyone? A payment is returned."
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

const secondsBetween = (from: string, to: string) => (Date.parse(to) - Date.parse(from)) / 1000;
