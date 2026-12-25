"use client";

import Link from "next/link";
import { useState } from "react";
import useSWR from "swr";
import { api, messageOf, useAction } from "@/lib/api";
import { money, time } from "@/lib/format";
import { useWaitingCount } from "@/lib/title";
import type { Dish, Order, OrderPage, OrderStatus } from "@/lib/types";
import { ConfirmButton } from "./confirm-button";
import { ErrorNotice } from "./notice";
import { useSession } from "./session";
import { LoadError, Loading } from "./states";

const RELOAD_MS = 5_000;

type Move = (order: Order, status: OrderStatus) => Promise<void>;

const COLUMNS: { status: OrderStatus; name: string; empty: string }[] = [
  { status: "PLACED", name: "New", empty: "New orders appear here" },
  { status: "ACCEPTED", name: "Cooking", empty: "Nothing on the stove" },
  { status: "READY", name: "Ready for pickup", empty: "Nothing waits for a rider" },
  { status: "PICKED_UP", name: "On the way", empty: "No food on the road" },
];

export function KitchenBoard() {
  const { id } = useSession();
  const menu = useSWR<{ items: Dish[] }>(`restaurants/${id}/menu`);
  const { data, error, mutate } = useSWR<OrderPage>("orders?status=PLACED,ACCEPTED,READY,PICKED_UP&limit=100", {
    refreshInterval: RELOAD_MS,
    // The kitchen's screen may show something else while an order arrives.
    refreshWhenHidden: true,
  });
  // Kept here and not in the card, because a refused order usually leaves its column.
  const [problem, setProblem] = useState<string | null>(null);

  // Oldest first: they have waited longest.
  const orders = (data?.orders ?? []).toReversed();
  const shown = orders.filter((order) => order.status !== "PLACED" || order.payment_status === "SUCCEEDED");
  const unpaid = orders.length - shown.length;
  useWaitingCount(shown.filter((order) => order.status === "PLACED").length, "Kitchen");

  const move: Move = async (order, status) => {
    setProblem(null);
    try {
      await api(`orders/${order.id}/status`, { body: { status } });
    } catch (reason) {
      setProblem(messageOf(reason));
    }
    await mutate();
  };

  if (!data) return error ? <LoadError error={error} retry={mutate} /> : <Loading />;
  return (
    <div className="grid gap-5">
      <h1>Kitchen</h1>
      {menu.data?.items.length === 0 && (
        <div className="card flex flex-wrap items-center justify-between gap-3 border-amber bg-amber-soft">
          <p>Customers can find you as soon as your menu has a dish.</p>
          <Link href="/kitchen/menu" className="button">Add your first dish</Link>
        </div>
      )}
      <ErrorNotice>{problem ?? (error ? messageOf(error) : null)}</ErrorNotice>
      <div className="grid items-start gap-4 sm:grid-cols-2 lg:grid-cols-4">
        {COLUMNS.map(({ status, name, empty }) => {
          const here = shown.filter((order) => order.status === status);
          return (
            <section key={status} aria-label={name}>
              <h2 className="mb-2 flex items-center justify-between">
                {name}
                <span className={`number min-w-7 rounded-control px-2 text-center ${here.length && status === "PLACED" ? "bg-tomato text-white" : "bg-line"}`}>{here.length}</span>
              </h2>
              {here.length === 0 ? (
                <p className="rounded-card border border-dashed border-line px-3 py-6 text-center text-sm text-muted">{empty}</p>
              ) : (
                <ul className="grid gap-3">
                  {here.map((order) => <Ticket key={order.id} order={order} move={move} />)}
                </ul>
              )}
            </section>
          );
        })}
      </div>
      {unpaid > 0 && (
        <p className="text-muted">
          {unpaid === 1 ? "1 more order is waiting for its payment." : `${unpaid} more orders are waiting for their payment.`}
        </p>
      )}
    </div>
  );
}

function Ticket({ order, move }: { order: Order; move: Move }) {
  const { run, pending } = useAction((status: OrderStatus) => move(order, status));
  const name = order.customer_name;
  return (
    <li className="card grid gap-3 p-3 sm:p-4">
      <div className="flex items-baseline justify-between gap-2">
        <p className="min-w-0 font-semibold break-words">{name}</p>
        <p className="number shrink-0 text-sm text-muted">{time(order.created_at)}</p>
      </div>
      <ul className="grid gap-1">
        {order.items.map((item) => (
          <li key={item.name} className="flex gap-2">
            <span className="number font-bold">{item.quantity} ×</span>
            <span className="min-w-0 break-words">{item.name}</span>
          </li>
        ))}
      </ul>
      <p className="number text-sm text-muted">{money(order.total)}</p>
      {order.status === "READY" && (
        <p className="text-sm font-medium">{order.rider_name ? `${order.rider_name} will pick this up` : "Looking for a rider"}</p>
      )}
      {order.status === "PICKED_UP" && <p className="text-sm font-medium">With {order.rider_name}</p>}
      {(order.status === "PLACED" || order.status === "ACCEPTED") && (
        <div className="grid gap-2">
          {order.status === "PLACED" ? (
            <button type="button" className="button" aria-label={`Accept order of ${name}`} onClick={() => run("ACCEPTED")} disabled={pending}>Accept</button>
          ) : (
            <button type="button" className="button" aria-label={`Food is ready for ${name}`} onClick={() => run("READY")} disabled={pending}>Food is ready</button>
          )}
          <ConfirmButton
            label="Cancel order"
            about={`of ${name}`}
            question={`Cancel the order of ${name}? The payment is returned.`}
            yes="Yes, cancel it"
            no="Keep the order"
            onConfirm={() => move(order, "CANCELLED")}
          />
        </div>
      )}
    </li>
  );
}
