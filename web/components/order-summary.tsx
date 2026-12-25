import { money } from "@/lib/format";
import { photoOf } from "@/lib/photos";
import type { Order } from "@/lib/types";
import { FoodPhoto } from "./food-photo";

export const dishes = (order: Order) => order.items.map((item) => `${item.quantity} × ${item.name}`).join(", ");

export function OrderSummary({ order, title = "Your order" }: { order: Order; title?: string }) {
  return (
    <section aria-label={title} className="card">
      <h2 className="mb-3">{title}</h2>
      <ul className="grid gap-2">
        {order.items.map((item) => (
          <li key={item.name} className="flex items-center justify-between gap-3">
            <FoodPhoto small src={photoOf(item.name)} className="h-10 w-12 shrink-0 rounded-control" />
            <span className="min-w-0 flex-1 break-words">{item.quantity} × {item.name}</span>
            <span className="number">{money(item.unit_price * item.quantity)}</span>
          </li>
        ))}
      </ul>
      <p className="mt-3 flex justify-between border-t border-line pt-3 font-bold">
        Total<span className="number">{money(order.total)}</span>
      </p>
    </section>
  );
}
