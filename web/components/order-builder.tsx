"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useRef } from "react";
import useSWR from "swr";
import { api, useAction } from "@/lib/api";
import { money } from "@/lib/format";
import { useStored } from "@/lib/stored";
import type { Dish, Restaurant } from "@/lib/types";
import { DeliveryPlace, useDeliveryPlace } from "./delivery-place";
import { ErrorNotice } from "./notice";
import { Empty, LoadError, Loading } from "./states";

const MOST_OF_ONE_DISH = 20;

/** Adds whole paise, because fractions such as 0.1 are not exact in a computer. */
const sum = (lines: { price: number; quantity: number }[]) =>
  lines.reduce((total, { price, quantity }) => total + Math.round(price * 100) * quantity, 0) / 100;

export function OrderBuilder({ id }: { id: string }) {
  const router = useRouter();
  const restaurant = useSWR<Restaurant>(`restaurants/${id}`);
  const menu = useSWR<{ items: Dish[] }>(`restaurants/${id}/menu`);
  const [basket, setBasket] = useStored<Record<string, number>>(`tomato.basket.${id}`, {});
  const [place] = useDeliveryPlace();
  const sent = useRef({ text: "", key: "" });

  const lines = (menu.data?.items ?? [])
    .map((dish) => ({ ...dish, quantity: basket[dish.id] ?? 0 }))
    .filter((line) => line.quantity > 0);

  const { run, pending, error } = useAction(async () => {
    if (!place) throw new Error("Show on the map where the food should go");
    const body = {
      restaurant_id: id,
      items: lines.map((line) => ({ menu_item_id: line.id, quantity: line.quantity })),
      delivery_location: place,
    };
    // The same order keeps its key, so trying again after a lost answer cannot place it twice.
    const text = JSON.stringify(body);
    if (sent.current.text !== text) sent.current = { text, key: crypto.randomUUID() };
    const order = await api<{ id: string }>("orders", { body, key: sent.current.key });
    setBasket({});
    router.push(`/orders/${order.id}`);
  });

  function change(dish: Dish, quantity: number) {
    setBasket({ ...basket, [dish.id]: Math.min(Math.max(quantity, 0), MOST_OF_ONE_DISH) });
  }

  const failed = menu.error ?? restaurant.error;
  if (failed && !menu.data) return <LoadError error={failed} retry={() => Promise.all([menu.mutate(), restaurant.mutate()])} />;

  return (
    <div className="grid gap-5">
      <div>
        <Link href="/restaurants" className="link">All restaurants</Link>
        <h1 className="mt-2 break-words">{restaurant.data?.name ?? "Menu"}</h1>
      </div>
      <div className="grid items-start gap-5 lg:grid-cols-[1fr_24rem]">
        <section aria-label="Menu">
          {!menu.data ? <Loading /> : menu.data.items.length === 0 ? <Empty>This restaurant has no dishes right now.</Empty> : (
            <ul className="card divide-y divide-line py-0 sm:py-0">
              {menu.data.items.map((dish) => {
                const quantity = basket[dish.id] ?? 0;
                return (
                  <li key={dish.id} className="flex items-center gap-4 py-3">
                    <div className="min-w-0 flex-1">
                      <p className="font-semibold break-words">{dish.name}</p>
                      <p className="number text-muted">{money(dish.price)}</p>
                    </div>
                    <div className="flex items-center">
                      {quantity > 0 && (
                        <>
                          <Step label={`Remove one ${dish.name}`} onClick={() => change(dish, quantity - 1)}>−</Step>
                          <span aria-live="polite" className="number w-9 text-center font-semibold">{quantity}</span>
                        </>
                      )}
                      <Step label={`Add one ${dish.name}`} onClick={() => change(dish, quantity + 1)} disabled={quantity >= MOST_OF_ONE_DISH}>+</Step>
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </section>
        <section aria-labelledby="basket" className="card grid gap-4 lg:sticky lg:top-6">
          <h2 id="basket">Your order</h2>
          {lines.length === 0 ? <p className="text-muted">Your basket is empty. Add a dish to start.</p> : (
            <>
              <ul className="grid gap-2">
                {lines.map((line) => (
                  <li key={line.id} className="flex justify-between gap-4">
                    <span className="min-w-0 break-words">{line.quantity} × {line.name}</span>
                    <span className="number">{money(sum([line]))}</span>
                  </li>
                ))}
              </ul>
              <p className="flex justify-between border-t border-line pt-3 text-lg font-bold">
                Total <span className="number">{money(sum(lines))}</span>
              </p>
            </>
          )}
          {/* Only the browser knows the saved place, so this waits until the page runs there. */}
          {menu.data && <div className="border-t border-line pt-2"><DeliveryPlace open={!place} /></div>}
          <ErrorNotice>{error}</ErrorNotice>
          <button type="button" className="button" onClick={() => run()} disabled={pending || lines.length === 0}>
            {pending ? "Placing your order…" : lines.length ? <>Place order <span className="number ml-2">({money(sum(lines))})</span></> : "Place order"}
          </button>
        </section>
      </div>
    </div>
  );
}

function Step({ label, ...button }: { label: string } & React.ComponentProps<"button">) {
  return <button type="button" aria-label={label} className="button button-quiet w-11 px-0 text-xl" {...button} />;
}
