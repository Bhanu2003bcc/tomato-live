import Link from "next/link";
import { type OrderStatus, STEPS } from "@/lib/types";
import { OrderList } from "./order-list";
import { STATUS_NAMES } from "./status-strip";

const STATUSES: OrderStatus[] = [...STEPS, "CANCELLED"];

/** The choice lives in the address, so it can be shared, and the back button works. */
export function AdminOrders({ status }: { status?: unknown }) {
  const chosen = STATUSES.find((known) => known === status);
  return (
    <div className="grid gap-5">
      <h1>Orders</h1>
      <nav aria-label="Show orders by step" className="flex flex-wrap gap-2">
        {[undefined, ...STATUSES].map((choice) => (
          <Link
            key={choice ?? "all"}
            href={choice ? `/admin/orders?status=${choice}` : "/admin/orders"}
            aria-current={choice === chosen ? "page" : undefined}
            className="button button-quiet px-3 text-sm aria-[current]:border-ink aria-[current]:bg-ink aria-[current]:text-white"
          >
            {choice ? STATUS_NAMES[choice] : "All"}
          </Link>
        ))}
      </nav>
      <OrderList
        key={chosen}
        empty={chosen ? "No orders are at this step." : "Nobody has ordered yet."}
        statuses={chosen && [chosen]}
        linkTo="/admin/orders"
      />
    </div>
  );
}
