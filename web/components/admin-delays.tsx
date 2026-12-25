"use client";

import Link from "next/link";
import { useState } from "react";
import useSWR from "swr";
import type { OrderStatus } from "@/lib/types";
import { Bars } from "./bars";
import { Empty, LoadError, Loading } from "./states";
import { StatusBadge } from "./status-strip";

const REASONS = {
  RESTAURANT_PREPARATION_DELAY: "Restaurant was slow",
  RIDER_UNAVAILABLE: "No rider was free",
  RIDER_ACCEPTANCE_DELAY: "Riders were slow to answer",
  PICKUP_DELAY: "Rider was slow to pick up",
  TRAFFIC_DELAY: "Traffic",
  DELIVERY_DELAY: "Way to the customer took long",
  SYSTEM_DELAY: "Problem in our system",
  UNKNOWN: "No single reason",
};
const SLOW_STEPS = {
  RESTAURANT_ACCEPTANCE: "Accepting the order",
  PREPARATION: "Cooking",
  RIDER_SEARCH: "Finding a rider",
  PICKUP: "Picking up",
  DELIVERY: "Delivering",
};
const RANGES = [[24, "Last 24 hours"], [168, "Last 7 days"]] as const;

type Reason = keyof typeof REASONS;
type Report = {
  late_orders: number;
  by_category: Partial<Record<Reason, number>>;
  orders: {
    order_id: string;
    status: OrderStatus;
    category: Reason;
    slow_step: keyof typeof SLOW_STEPS | null;
    minutes_taken: number;
    minutes_expected: number;
  }[];
};

export function AdminDelays() {
  const [hours, setHours] = useState<number>(RANGES[0][0]);
  const { data, error, mutate } = useSWR<Report>(`support/delays?hours=${hours}`, { refreshInterval: 60_000 });

  return (
    <div className="grid gap-5">
      <div>
        <h1>Delays</h1>
        <p className="mt-1 text-muted">Reasons come from fixed rules over recorded times.</p>
      </div>
      <fieldset className="flex flex-wrap gap-2">
        <legend className="sr-only">Time</legend>
        {RANGES.map(([value, name]) => (
          <label key={value} className="button button-quiet px-3 text-sm has-checked:border-ink has-checked:bg-ink has-checked:text-white has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-ink">
            <input type="radio" name="hours" className="sr-only" checked={hours === value} onChange={() => setHours(value)} />
            {name}
          </label>
        ))}
      </fieldset>
      {!data ? (
        error ? <LoadError error={error} retry={mutate} /> : <Loading />
      ) : data.late_orders === 0 ? (
        <Empty>No late orders in this time. Everything ran on time.</Empty>
      ) : (
        <Late report={data} />
      )}
    </div>
  );
}

function Late({ report }: { report: Report }) {
  const reasons = (Object.entries(report.by_category) as [Reason, number][]).sort(([, a], [, b]) => b - a);
  return (
    <>
      <section aria-labelledby="reasons" className="card">
        <h2 id="reasons" className="mb-2">{report.late_orders === 1 ? "1 late order" : `${report.late_orders} late orders`}</h2>
        <Bars label="Late orders by reason" rows={reasons.map(([reason, value]) => ({ key: reason, name: REASONS[reason], value }))} />
      </section>
      <section aria-labelledby="longest" className="card pb-0 sm:pb-0">
        <h2 id="longest">Longest delays</h2>
        <table className="table">
          <thead>
            <tr>
              <th scope="col">Reason</th>
              <th scope="col">Slow step</th>
              <th scope="col" className="max-sm:hidden">Took</th>
              <th scope="col">Too long by</th>
              <th scope="col" className="max-sm:hidden">Now</th>
            </tr>
          </thead>
          <tbody>
            {report.orders.map((order) => (
              <tr key={order.order_id}>
                <th scope="row"><Link href={`/admin/orders/${order.order_id}`} className="link">{REASONS[order.category]}</Link></th>
                <td>{order.slow_step ? SLOW_STEPS[order.slow_step] : "The whole order"}</td>
                <td className="number max-sm:hidden">{order.minutes_taken} min</td>
                <td className="number font-semibold">{order.minutes_taken - order.minutes_expected} min</td>
                <td className="max-sm:hidden"><StatusBadge status={order.status} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>
    </>
  );
}
