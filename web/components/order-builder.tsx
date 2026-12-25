"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useRef } from "react";
import useSWR from "swr";
import { api, useAction } from "@/lib/api";
import { money, price } from "@/lib/format";
import { photoOf, photosOf } from "@/lib/photos";
import { useStored } from "@/lib/stored";
import type { Dish, Restaurant } from "@/lib/types";
import { DeliveryPlace, useDeliveryPlace } from "./delivery-place";
import { FoodPhoto } from "./food-photo";
import { ErrorNotice } from "./notice";
import { Empty, LoadError } from "./states";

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

  // The name and the dishes appear together, so the page does not jump twice.
  const items = restaurant.data || restaurant.error ? menu.data?.items : undefined;
  const count = lines.reduce((total, line) => total + line.quantity, 0);
  const failed = menu.error ?? restaurant.error;
  if (failed && !menu.data) return <LoadError error={failed} retry={() => Promise.all([menu.mutate(), restaurant.mutate()])} />;

  return (
    <div className="grid gap-6">
      <div className="grid gap-4">
        <Link href="/restaurants" className="link justify-self-start">All restaurants</Link>
        <Banner photos={photosOf((items ?? []).map((dish) => dish.name))} loading={!items} />
        <h1 className="break-words sm:text-4xl">{items ? restaurant.data?.name ?? "Menu" : <TitleOnItsWay />}</h1>
      </div>
      <div className="grid items-start gap-8 lg:grid-cols-[1fr_24rem]">
        <section aria-label="Menu">
          {!items ? <LoadingDishes /> : items.length === 0 ? <Empty>This restaurant has no dishes right now.</Empty> : (
            <ul className="divide-y divide-line">
              {items.map((dish) => {
                const quantity = basket[dish.id] ?? 0;
                return (
                  <li key={dish.id} className="flex items-start justify-between gap-5 pt-5 pb-8 first:pt-0">
                    <div className="min-w-0 pt-1">
                      <p className="text-lg leading-snug font-bold break-words">{dish.name}</p>
                      <p className="number mt-1">{price(dish.price)}</p>
                    </div>
                    <div className="relative shrink-0">
                      <FoodPhoto small src={photoOf(dish.name)} className="h-28 w-36 rounded-card sm:h-32 sm:w-44" />
                      <div className="absolute inset-x-0 -bottom-5 mx-auto flex h-11 w-28 items-center justify-between overflow-hidden rounded-control border border-tomato bg-surface shadow-soft">
                        {quantity > 0 ? (
                          <>
                            <Step label={`Remove one ${dish.name}`} onClick={() => change(dish, quantity - 1)}>−</Step>
                            <span aria-live="polite" className="number font-bold text-tomato">{quantity}</span>
                            <Step label={`Add one ${dish.name}`} onClick={() => change(dish, quantity + 1)} disabled={quantity >= MOST_OF_ONE_DISH}>+</Step>
                          </>
                        ) : (
                          <Step wide label={`Add one ${dish.name}`} onClick={() => change(dish, 1)}>Add</Step>
                        )}
                      </div>
                    </div>
                  </li>
                );
              })}
            </ul>
          )}
        </section>
        <section id="basket" aria-labelledby="basket-title" className="card grid scroll-mt-4 gap-4 rounded-2xl shadow-soft lg:sticky lg:top-6">
          <h2 id="basket-title" className="text-xl font-bold">Your order</h2>
          {lines.length === 0 ? <p className="text-muted">Your basket is empty. Add a dish to start.</p> : (
            <>
              <ul className="grid gap-2">
                {lines.map((line) => (
                  <li key={line.id} className="flex items-center justify-between gap-3">
                    <FoodPhoto small src={photoOf(line.name)} className="h-10 w-12 shrink-0 rounded-control" />
                    <span className="min-w-0 flex-1 break-words">{line.quantity} × {line.name}</span>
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
      {count > 0 && (
        <a href="#basket" className="sticky bottom-3 z-10 flex min-h-14 items-center justify-between gap-3 rounded-card bg-tomato px-4 font-semibold text-white shadow-soft hover:bg-tomato-deep lg:hidden">
          <span className="number">{count} {count === 1 ? "dish" : "dishes"} · {money(sum(lines))}</span>
          View your order
        </a>
      )}
    </div>
  );
}

/** Two lines on phones, which most names need there. */
const TitleOnItsWay = () => <span className="block h-[2lh] w-3/4 animate-pulse rounded-control bg-line text-transparent sm:h-[1lh]">Menu</span>;

/** As tall as real dishes, so that the basket below them on phones stays where it is. */
function LoadingDishes() {
  return (
    <div role="status" className="divide-y divide-line">
      <span className="sr-only">Loading</span>
      {Array.from({ length: 5 }, (_, dish) => (
        <div key={dish} className="flex animate-pulse justify-between gap-5 pt-5 pb-8">
          <div className="mt-1 h-6 w-2/5 rounded bg-line" />
          <div className="h-28 w-36 shrink-0 rounded-card bg-line sm:h-32 sm:w-44" />
        </div>
      ))}
    </div>
  );
}

/** Up to four photos from the menu: one on phones, a large one with small ones beside it on wider screens. */
function Banner({ photos, loading }: { photos: string[]; loading: boolean }) {
  // The keys keep the grey box and the photos apart, so that the change does not count as movement.
  if (loading) return <div key="loading" className="h-44 animate-pulse rounded-2xl bg-line sm:h-72" />;
  const [large, ...small] = photos;
  if (!large) return null;
  const beside = small.length >= 3 ? small.slice(0, 3) : small.slice(0, 1);
  return (
    <div key="photos" className={`grid h-44 gap-2 overflow-hidden rounded-2xl sm:h-72 ${beside.length ? "sm:grid-cols-[2fr_1fr]" : ""} ${beside.length === 3 ? "lg:grid-cols-[2fr_1fr_1fr]" : ""}`}>
      <FoodPhoto src={large} first className={`h-full min-h-0 w-full ${beside.length === 3 ? "lg:row-span-2" : ""}`} />
      {beside.map((photo, index) => (
        <FoodPhoto
          key={photo}
          src={photo}
          className={`hidden h-full min-h-0 w-full ${index === 0 ? "sm:block" : "lg:block"} ${beside.length === 3 && index === 0 ? "lg:row-span-2" : ""}`}
        />
      ))}
    </div>
  );
}

function Step({ label, wide, ...button }: { label: string; wide?: boolean } & React.ComponentProps<"button">) {
  const size = wide ? "w-full text-base" : "w-10 text-xl";
  return <button type="button" aria-label={label} className={`h-full font-bold text-tomato transition-colors hover:bg-tomato-soft disabled:opacity-40 ${size}`} {...button} />;
}
