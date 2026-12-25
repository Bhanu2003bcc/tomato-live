"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useState } from "react";
import useSWR from "swr";
import { distance, price } from "@/lib/format";
import { coverOf, CRAVINGS, photoUrl } from "@/lib/photos";
import type { RestaurantEntry } from "@/lib/types";
import { DeliveryPlace, useDeliveryPlace } from "./delivery-place";
import { FoodPhoto } from "./food-photo";
import { Empty, LoadError } from "./states";

const TYPING_PAUSE_MS = 300;

/** The search a page address carries. */
const searchIn = (address: Pick<URLSearchParams, "get">) => (address.get("q") ?? "").slice(0, 100).trim();

export function RestaurantList() {
  const address = searchIn(useSearchParams());
  const [text, setText] = useState(address);
  const [search, setSearch] = useState(address);
  const [lastAddress, setLastAddress] = useState(address);
  if (address !== lastAddress) {
    setLastAddress(address);
    // Somebody searching chose "Restaurants" in the menu: show them all again.
    if (!address && search) {
      setText("");
      setSearch("");
    }
  }
  const [place] = useDeliveryPlace();
  useEffect(() => {
    const timer = setTimeout(() => setSearch(text.trim()), TYPING_PAUSE_MS);
    return () => clearTimeout(timer);
  }, [text]);
  // The address keeps the search, so going back from a menu shows the same list. Writing it while the page starts, before
  // Next.js has its own record of the page there, would break the way back.
  useEffect(() => {
    if (search === searchIn(new URLSearchParams(window.location.search))) return;
    window.history.replaceState(null, "", search ? `?${new URLSearchParams({ q: search })}` : window.location.pathname);
  }, [search]);

  function crave(word: string) {
    const next = search.toLowerCase() === word.toLowerCase() ? "" : word;
    setText(next);
    setSearch(next);
  }

  const query = new URLSearchParams();
  if (search) query.set("q", search);
  if (place) {
    query.set("lat", place.lat.toFixed(3));
    query.set("lng", place.lng.toFixed(3));
  }
  const path = query.size ? `restaurants?${query}` : "restaurants";
  const { data, error, mutate } = useSWR<{ restaurants: RestaurantEntry[] }>(path);

  return (
    <div className="grid grid-cols-1 gap-8 sm:gap-10">
      <div className="grid gap-3">
        <h1 className="sm:text-4xl">What are you craving?</h1>
        <div className="grid items-start gap-3 lg:grid-cols-[1fr_22rem]">
          <div className="relative">
            <svg viewBox="0 0 24 24" aria-hidden fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" className="pointer-events-none absolute top-4 left-4 size-6 text-tomato">
              <circle cx="11" cy="11" r="7" /><path d="m20 20-3.8-3.8" />
            </svg>
            <input
              type="search"
              aria-label="Search for a restaurant or a dish"
              placeholder="Search for a restaurant or a dish"
              maxLength={100}
              value={text}
              onChange={(event) => setText(event.target.value)}
              className="input min-h-14 rounded-card pl-12 shadow-soft"
            />
          </div>
          <section aria-label="Delivery place" className="rounded-card border border-line bg-surface px-4 py-1.5 shadow-soft"><DeliveryPlace /></section>
        </div>
      </div>

      <section aria-label="Popular dishes" className="-mx-4 sm:-mx-6">
        <ul className="flex snap-x scroll-px-4 gap-3 overflow-x-auto px-4 pb-2 sm:scroll-px-6 sm:gap-5 sm:px-6">
          {CRAVINGS.map(({ word, photo }) => {
            const chosen = search.toLowerCase() === word.toLowerCase();
            return (
              <li key={word} className="shrink-0 snap-start">
                <button type="button" aria-pressed={chosen} onClick={() => crave(word)} className="group grid w-20 justify-items-center gap-2 py-1 sm:w-28">
                  <span className={`overflow-hidden rounded-full ring-offset-2 transition ${chosen ? "ring-3 ring-tomato" : "ring-0"}`}>
                    <FoodPhoto small src={photoUrl(photo)} className="size-20 rounded-full transition duration-300 group-hover:scale-108 sm:size-28" />
                  </span>
                  <span className={`text-sm sm:text-base ${chosen ? "font-bold text-tomato" : "font-medium"}`}>{word}</span>
                </button>
              </li>
            );
          })}
        </ul>
      </section>

      <section aria-labelledby="results" className="grid gap-4">
        <h2 id="results" className="text-xl font-bold break-words sm:text-2xl">
          {search ? `Places for “${search}”` : place ? "Restaurants near you" : "Restaurants"}
        </h2>
        {error && !data ? (
          <LoadError error={error} retry={mutate} />
        ) : !data ? (
          <LoadingCards />
        ) : data.restaurants.length === 0 ? (
          <Empty>{search ? `We found nothing for “${search}”. Try another dish or restaurant.` : "No restaurant has opened here yet."}</Empty>
        ) : (
          <ul className="grid gap-x-6 gap-y-8 sm:grid-cols-2 lg:grid-cols-3">
            {data.restaurants.map((restaurant, index) => (
              <li key={restaurant.id}><Card restaurant={restaurant} search={search} first={index === 0} /></li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}

function Card({ restaurant, search, first }: { restaurant: RestaurantEntry; search: string; first: boolean }) {
  // A server from before these fields sends neither.
  const { id, name, distance_meters, dishes = [], price_from } = restaurant;
  return (
    <Link href={`/restaurants/${id}`} className="group block">
      <span className="relative block overflow-hidden rounded-2xl">
        <FoodPhoto src={coverOf(id, dishes, search)} first={first} className="aspect-4/3 w-full transition duration-500 group-hover:scale-104" />
        {price_from !== undefined && (
          <span className="number absolute bottom-3 left-3 rounded-control bg-surface px-2.5 py-1 text-sm font-bold shadow-soft">From {price(price_from)}</span>
        )}
      </span>
      <span className="mt-3 flex items-start justify-between gap-3">
        <span className="min-w-0 text-lg leading-snug font-bold break-words group-hover:text-tomato">{name}</span>
        {distance_meters !== null && (
          <span className="number mt-0.5 shrink-0 rounded-control bg-leaf-soft px-2 py-0.5 text-sm font-semibold text-leaf">{distance(distance_meters)}</span>
        )}
      </span>
      {dishes.length > 0 && <span className="mt-1 line-clamp-1 text-muted">{dishes.join(", ")}</span>}
    </Link>
  );
}

function LoadingCards() {
  return (
    <div role="status" className="grid gap-x-6 gap-y-8 sm:grid-cols-2 lg:grid-cols-3">
      <span className="sr-only">Loading</span>
      {Array.from({ length: 6 }, (_, card) => (
        <div key={card} className="animate-pulse">
          <div className="aspect-4/3 rounded-2xl bg-line" />
          <div className="mt-3 h-5 w-2/3 rounded bg-line" />
          <div className="mt-2 h-4 w-5/6 rounded bg-line" />
        </div>
      ))}
    </div>
  );
}
