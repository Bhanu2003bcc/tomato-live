"use client";

import Link from "next/link";
import useSWRInfinite from "swr/infinite";
import { dayAndTime, money } from "@/lib/format";
import { coverOf } from "@/lib/photos";
import type { OrderPage, OrderStatus } from "@/lib/types";
import { FoodPhoto } from "./food-photo";
import { dishes } from "./order-summary";
import { Empty, LoadError, Loading } from "./states";
import { StatusBadge } from "./status-strip";

type Props = {
  empty: string;
  statuses?: OrderStatus[];
  /** Where each order leads, such as /orders. Without it the entries are plain text. */
  linkTo?: string;
  /** Whose name each entry carries. */
  by?: "restaurant" | "customer";
};

export function OrderList({ empty, statuses, linkTo, by = "restaurant" }: Props) {
  const { data, error, mutate, size, setSize, isValidating } = useSWRInfinite<OrderPage>((page, previous: OrderPage | null) => {
    if (previous && !previous.next) return null;
    const query = new URLSearchParams({ limit: "20" });
    if (statuses) query.set("status", statuses.join());
    if (previous?.next) query.set("after", previous.next);
    return `orders?${query}`;
  }, { keepPreviousData: false });
  if (!data) return error ? <LoadError error={error} retry={mutate} /> : <Loading />;

  const orders = data.flatMap((page) => page.orders);
  if (orders.length === 0) return <Empty>{empty}</Empty>;
  const loadingMore = isValidating && data.length < size;
  return (
    <div className="grid gap-4">
      <ul className="card divide-y divide-line py-0 sm:py-0">
        {orders.map((order) => {
          const entry = (
            <>
              <FoodPhoto small src={coverOf(order.id, order.items.map((item) => item.name))} className="size-14 shrink-0 rounded-control sm:h-18 sm:w-24" />
              <span className="min-w-0 flex-1">
                <span className="block font-semibold break-words group-hover:text-tomato">{by === "customer" ? order.customer_name : order.restaurant.name}</span>
                <span className="block text-sm break-words text-muted">{dishes(order)}</span>
                <span className="block text-sm text-muted">{dayAndTime(order.created_at)}</span>
              </span>
              <span className="grid shrink-0 justify-items-end gap-1.5">
                <span className="number font-semibold">{money(order.total)}</span>
                <StatusBadge status={order.status} />
              </span>
            </>
          );
          const layout = "group flex items-center gap-4 py-3";
          return (
            <li key={order.id}>
              {linkTo ? <Link href={`${linkTo}/${order.id}`} className={layout}>{entry}</Link> : <div className={layout}>{entry}</div>}
            </li>
          );
        })}
      </ul>
      {error && <LoadError error={error} retry={mutate} />}
      {data.at(-1)?.next && (
        <button type="button" className="button button-quiet justify-self-center" onClick={() => setSize(size + 1)} disabled={loadingMore}>
          {loadingMore ? "Loading…" : "Show older orders"}
        </button>
      )}
    </div>
  );
}
