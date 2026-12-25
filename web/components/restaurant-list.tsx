"use client";

import Link from "next/link";
import { useEffect, useState } from "react";
import useSWR from "swr";
import { distance } from "@/lib/format";
import type { RestaurantEntry } from "@/lib/types";
import { DeliveryPlace, useDeliveryPlace } from "./delivery-place";
import { Empty, LoadError, Loading } from "./states";

const TYPING_PAUSE_MS = 300;

export function RestaurantList() {
  const [text, setText] = useState("");
  const [search, setSearch] = useState("");
  const [place] = useDeliveryPlace();
  useEffect(() => {
    const timer = setTimeout(() => setSearch(text.trim()), TYPING_PAUSE_MS);
    return () => clearTimeout(timer);
  }, [text]);

  const query = new URLSearchParams();
  if (search) query.set("q", search);
  if (place) {
    query.set("lat", place.lat.toFixed(3));
    query.set("lng", place.lng.toFixed(3));
  }
  const path = query.size ? `restaurants?${query}` : "restaurants";
  const { data, error, mutate } = useSWR<{ restaurants: RestaurantEntry[] }>(path);

  return (
    <div className="grid gap-5">
      <h1>Restaurants</h1>
      <section aria-label="Delivery place" className="card py-2 sm:py-2"><DeliveryPlace /></section>
      <input
        type="search"
        aria-label="Search restaurants"
        placeholder="Search by name"
        maxLength={100}
        value={text}
        onChange={(event) => setText(event.target.value)}
        className="input"
      />
      {error && !data ? (
        <LoadError error={error} retry={mutate} />
      ) : !data ? (
        <Loading />
      ) : data.restaurants.length === 0 ? (
        <Empty>{search ? `No restaurant has “${search}” in its name.` : "No restaurant has opened here yet."}</Empty>
      ) : (
        <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {data.restaurants.map((restaurant) => (
            <li key={restaurant.id}>
              <Link href={`/restaurants/${restaurant.id}`} className="card group flex h-full min-h-18 items-center justify-between gap-4 transition duration-150 hover:-translate-y-0.5 hover:border-edge">
                <span className="text-lg font-semibold break-words group-hover:text-tomato">{restaurant.name}</span>
                {restaurant.distance_meters !== null && (
                  <span className="number shrink-0 text-muted">{distance(restaurant.distance_meters)}</span>
                )}
              </Link>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
