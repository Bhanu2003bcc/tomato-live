"use client";

import Link from "next/link";
import useSWR from "swr";
import { messageOf } from "@/lib/api";
import { dayAndTime, duration, money } from "@/lib/format";
import { type OrderStatus, STEPS } from "@/lib/types";
import { Bars } from "./bars";
import { ErrorNotice } from "./notice";
import { LoadError, Loading } from "./states";
import { STATUS_NAMES } from "./status-strip";

type Overview = {
  since: string;
  orders: Record<OrderStatus, number>;
  delivered_total: number;
  waiting_for_rider: number;
  longest_wait_seconds: number;
  riders_online: number | null;
};

const RELOAD_MS = 10_000;
/** The backend counts an order as late after the same time without a rider. */
const LONG_WAIT_SECONDS = 300;

export function AdminOverview() {
  const { data, error, mutate } = useSWR<Overview>("admin/overview", { refreshInterval: RELOAD_MS });
  if (!data) return error ? <LoadError error={error} retry={mutate} /> : <Loading />;

  const statuses: OrderStatus[] = [...STEPS, "CANCELLED"];
  const placed = statuses.reduce((sum, status) => sum + data.orders[status], 0);
  const { waiting_for_rider: waiting, longest_wait_seconds: wait, riders_online: riders } = data;
  return (
    <div className="grid gap-5">
      <div>
        <h1>Overview</h1>
        <p className="mt-1 text-muted">Since {dayAndTime(data.since)}. Updates by itself.</p>
      </div>
      <ErrorNotice>{error && `These numbers may be old. ${messageOf(error)}`}</ErrorNotice>
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <Tile name="Orders placed" value={String(placed)} href="/admin/orders" />
        <Tile name="Delivered orders are worth" value={money(data.delivered_total)} />
        <Tile
          name="Waiting for a rider"
          value={String(waiting)}
          note={waiting === 0 ? "Every ready order has one" : `The longest for ${duration(wait)}`}
          href="/admin/orders?status=READY"
          urgent={wait >= LONG_WAIT_SECONDS}
        />
        <Tile name="Riders online" value={riders === null ? "–" : String(riders)} note={riders === null ? "Not known right now" : undefined} href="/admin/riders" />
      </div>
      <section aria-labelledby="steps" className="card">
        <h2 id="steps" className="mb-2">Orders by step</h2>
        <Bars
          label="Orders by step"
          rows={statuses.map((status) => ({
            key: status, name: STATUS_NAMES[status], value: data.orders[status], href: `/admin/orders?status=${status}`,
          }))}
        />
      </section>
    </div>
  );
}

type TileProps = { name: string; value: string; note?: string; href?: string; urgent?: boolean };

function Tile({ name, value, note, href, urgent = false }: TileProps) {
  return (
    <div className={`card relative ${urgent ? "border-amber bg-amber-soft" : ""} ${href ? "transition duration-150 hover:-translate-y-0.5 hover:border-edge" : ""}`}>
      <p className="text-muted">
        {/* The link covers the whole tile. */}
        {href ? <Link href={href} className="after:absolute after:inset-0 after:rounded-card">{name}</Link> : name}
      </p>
      <p className="mt-1 text-3xl font-bold tracking-tight">{value}</p>
      {note && <p className={`mt-1 text-sm ${urgent ? "font-semibold text-amber" : "text-muted"}`}>{note}</p>}
    </div>
  );
}
